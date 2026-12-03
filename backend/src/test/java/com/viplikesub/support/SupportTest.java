package com.viplikesub.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import com.viplikesub.OrderIntegrationTest;
import com.viplikesub.common.ApiException;
import com.viplikesub.order.Order;
import com.viplikesub.order.OrderStatus;

class SupportTest extends OrderIntegrationTest {

	private static final String URL = "/api/support/orders";
	private static final String ADMIN_URL = "/api/admin/support";

	@Autowired
	SupportService support;
	@Autowired
	SupportRequestRepository requests;

	private String pid(Order o) {
		return submission(o).getPartnerOrderId();
	}

	private Order sent(Ready r) {
		Order o = place(r, link(), 1000);
		submitWorker.runOnce();
		return o;
	}

	private static void assertCode(Throwable t, HttpStatus status, String code) {
		assertThat(((ApiException) t).getStatus()).isEqualTo(status);
		assertThat(((ApiException) t).getCode()).isEqualTo(code);
	}

	@Test
	void listsOnlyMyUnsuccessfulOrders() throws Exception {
		Ready r = ready("100000");
		Order done = sent(r);
		FAKE.status(pid(done), "Completed", 0);
		syncWorker.runOnce();
		Order canceled = sent(r);
		FAKE.status(pid(canceled), "Canceled", 1000);
		syncWorker.runOnce();
		Order queued = place(r, link(), 1000);
		place(ready("100000"), link(), 1000);

		mvc.perform(auth(get(URL), r.customer().token())).andExpect(status().isOk())
				.andExpect(jsonPath("$.total").value(2))
				.andExpect(jsonPath("$.items[0].orderId").value(queued.getId()))
				.andExpect(jsonPath("$.items[0].packageId").value(r.pkg().getId()))
				.andExpect(jsonPath("$.items[1].orderId").value(canceled.getId()))
				.andExpect(jsonPath("$.items[1].refunded").value("50.00"));
		mvc.perform(auth(get(URL).param("size", "1").param("page", "1"), r.customer().token()))
				.andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].orderId").value(canceled.getId()));
		mvc.perform(get(URL)).andExpect(status().isUnauthorized());
	}

	@Test
	void customerNeverSeesPartnerFields() throws Exception {
		Ready r = ready("100000");
		Order o = sent(r);
		FAKE.status(pid(o), "In progress", 400);
		syncWorker.runOnce();
		support.create(r.customer().id(), o.getId(), "chậm");
		String body = body(mvc.perform(auth(get(URL), r.customer().token())).andReturn());
		assertThat(body.toLowerCase()).contains("orderid").doesNotContain("partner", "smm17", "in progress", "lasterror",
				"submission");
		mvc.perform(auth(get(ADMIN_URL), r.customer().token())).andExpect(status().isForbidden());
	}

	@Test
	void requestValidation() throws Exception {
		Ready r = ready("100000");
		Order o = place(r, link(), 1000);
		Long me = r.customer().id();
		String url = URL + "/" + o.getId();
		assertThatThrownBy(() -> support.create(me, o.getId(), "  "))
				.satisfies(t -> assertCode(t, HttpStatus.BAD_REQUEST, "validation"));
		assertThatThrownBy(() -> support.create(me, o.getId(), null))
				.satisfies(t -> assertCode(t, HttpStatus.BAD_REQUEST, "validation"));
		assertThatThrownBy(() -> support.create(me, o.getId(), "x".repeat(501)))
				.satisfies(t -> assertCode(t, HttpStatus.BAD_REQUEST, "validation"));
		mvc.perform(auth(json(post(url), "{\"message\":\"x\"}"), register().token())).andExpect(status().isNotFound());
		assertThat(requests.countByOrderId(o.getId())).isZero();
		mvc.perform(auth(json(post(url), "{\"message\":\" %s \"}".formatted("x".repeat(500))), r.customer().token()))
				.andExpect(status().isCreated()).andExpect(jsonPath("$.state").value("OPEN"))
				.andExpect(jsonPath("$.message").value("x".repeat(500)));
		mvc.perform(auth(json(post(url), "{\"message\":\"nữa\"}"), r.customer().token()))
				.andExpect(status().isConflict());
	}

	@Test
	void completedOrderCannotBeRequested() throws Exception {
		Ready r = ready("100000");
		Order o = sent(r);
		FAKE.status(pid(o), "Completed", 0);
		syncWorker.runOnce();
		assertThatThrownBy(() -> support.create(r.customer().id(), o.getId(), "x"))
				.satisfies(t -> assertCode(t, HttpStatus.CONFLICT, "order_completed"));
	}

	@Test
	void concurrentRequestsCreateExactlyOne() throws Exception {
		Ready r = ready("100000");
		Order o = place(r, link(), 1000);
		int n = 6;
		CyclicBarrier barrier = new CyclicBarrier(n);
		Callable<String> job = () -> {
			barrier.await();
			try {
				support.create(r.customer().id(), o.getId(), "trùng");
				return "ok";
			} catch (ApiException e) {
				return e.getCode();
			}
		};
		try (var pool = Executors.newFixedThreadPool(n)) {
			List<Future<String>> results = pool.invokeAll(Collections.nCopies(n, job));
			int ok = 0;
			for (Future<String> f : results) {
				if (f.get().equals("ok")) {
					ok++;
				} else {
					assertThat(f.get()).isEqualTo("already_open");
				}
			}
			assertThat(ok).isEqualTo(1);
		}
		assertThat(requests.countByOrderId(o.getId())).isEqualTo(1);
	}

	@Test
	void adminSeesPartnerStatusAndResolvesWithAudit() throws Exception {
		Ready r = ready("100000");
		Order o = sent(r);
		FAKE.status(pid(o), "In progress", 400);
		syncWorker.runOnce();
		Long id = support.create(r.customer().id(), o.getId(), "đơn chạy chậm").getId();
		String admin = adminToken();
		mvc.perform(auth(get(ADMIN_URL).param("state", "OPEN"), admin)).andExpect(status().isOk())
				.andExpect(jsonPath("$.items[0].id").value(id))
				.andExpect(jsonPath("$.items[0].username").value(r.customer().username()))
				.andExpect(jsonPath("$.items[0].message").value("đơn chạy chậm"))
				.andExpect(jsonPath("$.items[0].partnerStatus").value("In progress"))
				.andExpect(jsonPath("$.items[0].partnerStatusAt").isNotEmpty())
				.andExpect(jsonPath("$.items[0].partnerOrderId").value(pid(o)))
				.andExpect(jsonPath("$.items[0].partnerServiceId").value(r.pkg().getPartnerServiceId()))
				.andExpect(jsonPath("$.items[0].submissionState").value("SENT"));

		String resolve = ADMIN_URL + "/" + id + "/resolve";
		mvc.perform(auth(json(post(resolve), "{\"reply\":\"x\"}"), r.customer().token())).andExpect(status().isForbidden());
		mvc.perform(auth(json(post(resolve), "{\"reply\":\" \"}"), admin)).andExpect(status().isBadRequest());
		mvc.perform(auth(json(post(resolve), "{\"reply\":\"Bên SMM17 chậm\"}"), admin)).andExpect(status().isBadRequest());
		mvc.perform(auth(json(post(resolve), "{\"reply\":\"Đơn vẫn đang chạy\"}"), admin)).andExpect(status().isOk());
		mvc.perform(auth(json(post(resolve), "{\"reply\":\"lần 2\"}"), admin)).andExpect(status().isConflict());
		mvc.perform(auth(json(post(ADMIN_URL + "/999999999/resolve"), "{\"reply\":\"x\"}"), admin))
				.andExpect(status().isNotFound());

		SupportRequest done = requests.findById(id).orElseThrow();
		assertThat(done.getResolvedBy()).isEqualTo(adminId());
		assertThat(done.getResolvedAt()).isNotNull();
		assertThat(jdbc.queryForObject("select count(*) from audit_log where action = 'SUPPORT_RESOLVE' and target_id = ?"
				+ " and reason = 'Đơn vẫn đang chạy' and actor_id = ?", Long.class, String.valueOf(id), adminId()))
				.isEqualTo(1);
		mvc.perform(auth(get(ADMIN_URL).param("state", "RESOLVED"), admin))
				.andExpect(jsonPath("$.items[0].id").value(id));
		mvc.perform(auth(get(URL), r.customer().token()))
				.andExpect(jsonPath("$.items[0].request.state").value("RESOLVED"))
				.andExpect(jsonPath("$.items[0].request.reply").value("Đơn vẫn đang chạy"));
		// Không đụng ví / trạng thái đơn; đóng rồi thì gửi yêu cầu mới được, bảng hiện yêu cầu mới nhất.
		assertThat(order(o).getStatus()).isEqualTo(OrderStatus.PROCESSING);
		assertThat(balance(r.customer())).isEqualByComparingTo("99950");
		support.create(r.customer().id(), o.getId(), "vẫn chậm");
		mvc.perform(auth(get(URL), r.customer().token()))
				.andExpect(jsonPath("$.items[0].request.state").value("OPEN"))
				.andExpect(jsonPath("$.items[0].request.message").value("vẫn chậm"));
	}

	@Test
	void orderWithoutPartnerStatusShowsNull() throws Exception {
		Ready r = ready("100000");
		Order o = place(r, link(), 1000);
		support.create(r.customer().id(), o.getId(), "chưa chạy");
		mvc.perform(auth(get(ADMIN_URL).param("state", "OPEN"), adminToken()))
				.andExpect(jsonPath("$.items[0].orderId").value(o.getId()))
				.andExpect(jsonPath("$.items[0].partnerStatus").isEmpty())
				.andExpect(jsonPath("$.items[0].partnerOrderId").isEmpty())
				.andExpect(jsonPath("$.items[0].submissionState").value("QUEUED"));
	}
}
