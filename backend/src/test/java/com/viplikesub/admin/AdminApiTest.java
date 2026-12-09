package com.viplikesub.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.jayway.jsonpath.JsonPath;
import com.viplikesub.IntegrationTest;
import com.viplikesub.audit.AuditLogRepository;

class AdminApiTest extends IntegrationTest {

	@Autowired
	AuditLogRepository auditLogs;

	@Test
	void adjustBalanceRequiresReasonAndIsAudited() throws Exception {
		Account a = register();
		String admin = adminToken();

		mvc.perform(json(auth(post("/api/admin/users/" + a.id() + "/adjust"), admin), """
				{"direction":"CREDIT","amount":"5000","reason":""}"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fields.reason").exists());

		mvc.perform(json(auth(post("/api/admin/users/" + a.id() + "/adjust"), admin), """
				{"direction":"CREDIT","amount":"5000","reason":"Tặng thử"}"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.type").value("ADMIN_CREDIT"))
				.andExpect(jsonPath("$.amount").value("5000.00"))
				.andExpect(jsonPath("$.balanceAfter").value("5000.00"));

		mvc.perform(json(auth(post("/api/admin/users/" + a.id() + "/adjust"), admin), """
				{"direction":"DEBIT","amount":"5000.01","reason":"Trừ quá"}"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error").value("insufficient_balance"));

		mvc.perform(json(auth(post("/api/admin/users/" + a.id() + "/adjust"), admin), """
				{"direction":"DEBIT","amount":"1500","reason":"Thu hồi"}"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.amount").value("-1500.00"));

		mvc.perform(auth(get("/api/me/wallet"), a.token())).andExpect(jsonPath("$.balance").value("3500.00"));
		mvc.perform(auth(get("/api/me/wallet/transactions"), a.token()))
				.andExpect(jsonPath("$.total").value(2))
				.andExpect(jsonPath("$.items[0].reason").value("Thu hồi"));
		assertThat(auditLogs.findByTargetTypeAndTargetIdOrderByIdAsc("user", a.id().toString()))
				.extracting("action").containsExactly("WALLET_CREDIT", "WALLET_DEBIT");
	}

	@Test
	void nonPositiveAdjustAmountIsRejected() throws Exception {
		Account a = register();
		mvc.perform(json(auth(post("/api/admin/users/" + a.id() + "/adjust"), adminToken()), """
				{"direction":"CREDIT","amount":"0","reason":"x"}"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fields.amount").exists());
	}

	@Test
	void lockUnlockRequireReasonAndAdminCannotLockSelf() throws Exception {
		Account a = register();
		String admin = adminToken();

		mvc.perform(json(auth(post("/api/admin/users/" + a.id() + "/lock"), admin), "{\"reason\":\"\"}"))
				.andExpect(status().isBadRequest());
		mvc.perform(json(auth(post("/api/admin/users/" + a.id() + "/lock"), admin), "{\"reason\":\"spam\"}"))
				.andExpect(status().isOk());
		mvc.perform(json(auth(post("/api/admin/users/" + a.id() + "/lock"), admin), "{\"reason\":\"lần 2\"}"))
				.andExpect(status().isConflict());
		mvc.perform(json(auth(post("/api/admin/users/" + a.id() + "/unlock"), admin), "{\"reason\":\"đã xử lý\"}"))
				.andExpect(status().isOk());
		login(a.username(), a.password());

		mvc.perform(json(auth(post("/api/admin/users/" + adminId() + "/lock"), admin), "{\"reason\":\"x\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error").value("self_lock"));
	}

	@Test
	void userListFiltersOnServerAndPaginates() throws Exception {
		Account a = register();
		String admin = adminToken();
		mvc.perform(auth(get("/api/admin/users").param("q", a.username()), admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.total").value(1))
				.andExpect(jsonPath("$.items[0].username").value(a.username()))
				.andExpect(jsonPath("$.items[0].balance").value("0.00"));
		mvc.perform(auth(get("/api/admin/users").param("size", "1"), admin))
				.andExpect(jsonPath("$.size").value(1))
				.andExpect(jsonPath("$.items.length()").value(1));
		mvc.perform(auth(get("/api/admin/users").param("q", a.username()).param("locked", "true"), admin))
				.andExpect(jsonPath("$.total").value(0));
	}

	@Test
	void topupFlowThroughApi() throws Exception {
		Account a = register();
		String admin = adminToken();

		String created = body(mvc.perform(json(auth(post("/api/me/topups"), a.token()), "{\"amount\":200000,\"senderName\":\"NGUYEN VAN A\"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("PENDING"))
				.andReturn());
		Integer topupId = JsonPath.read(created, "$.id");
		String code = JsonPath.read(created, "$.code");

		mvc.perform(auth(get("/api/admin/topups").param("status", "PENDING").param("q", code.toLowerCase()), admin))
				.andExpect(jsonPath("$.total").value(1))
				.andExpect(jsonPath("$.items[0].username").value(a.username()));

		mvc.perform(auth(post("/api/admin/topups/" + topupId + "/approve"), admin)).andExpect(status().isOk());
		mvc.perform(auth(post("/api/admin/topups/" + topupId + "/approve"), admin)).andExpect(status().isConflict());

		mvc.perform(auth(get("/api/me/wallet"), a.token())).andExpect(jsonPath("$.balance").value("200000.00"));
		mvc.perform(auth(get("/api/me/topups"), a.token())).andExpect(jsonPath("$.items[0].status").value("APPROVED"));
	}

	@Test
	void customerCannotApproveOwnTopup() throws Exception {
		Account a = register();
		String created = body(mvc.perform(json(auth(post("/api/me/topups"), a.token()), "{\"amount\":200000,\"senderName\":\"NGUYEN VAN A\"}"))
				.andReturn());
		Integer topupId = JsonPath.read(created, "$.id");
		mvc.perform(auth(post("/api/admin/topups/" + topupId + "/approve"), a.token()))
				.andExpect(status().isForbidden());
	}

	@Test
	void bankSettingsShowUpInTopupInfo() throws Exception {
		Account a = register();
		mvc.perform(json(auth(put("/api/admin/settings/bank"), adminToken()), """
				{"bankName":"Vietcombank","accountNumber":"0123456789","accountName":"NGUYEN VAN A"}"""))
				.andExpect(status().isOk());
		mvc.perform(auth(get("/api/topup-info"), a.token()))
				.andExpect(jsonPath("$.bankName").value("Vietcombank"))
				.andExpect(jsonPath("$.accountNumber").value("0123456789"))
				.andExpect(jsonPath("$.min").value("10000.00"))
				.andExpect(jsonPath("$.max").value("50000000.00"));
		mvc.perform(json(auth(put("/api/admin/settings/bank"), a.token()), """
				{"bankName":"x","accountNumber":"1","accountName":"y"}"""))
				.andExpect(status().isForbidden());
	}
}
