package com.viplikesub.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;

import com.jayway.jsonpath.JsonPath;
import com.viplikesub.CatalogIntegrationTest;
import com.viplikesub.FakeSmm17;
import com.viplikesub.FakeSmm17.Response;

class AdminPartnerApiTest extends CatalogIntegrationTest {

	@Test
	void statusAndCheckNeverExposeKey() throws Exception {
		String admin = adminToken();
		FAKE.respond("balance", Response.json("{\"error\":\"key " + FakeSmm17.KEY + " expired\"}"));
		String failed = body(mvc.perform(auth(post("/api/admin/partner/check"), admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.enabled").value(true))
				.andExpect(jsonPath("$.keyConfigured").value(true))
				.andReturn());
		assertThat(failed).doesNotContain(FakeSmm17.KEY).contains("***");

		FAKE.reset();
		String ok = body(mvc.perform(auth(post("/api/admin/partner/check"), admin))
				.andExpect(jsonPath("$.balance").value("1500000.50"))
				.andExpect(jsonPath("$.currency").value("VND"))
				.andExpect(jsonPath("$.ratePer").value(1000))
				.andReturn());
		assertThat(ok).doesNotContain(FakeSmm17.KEY);
		mvc.perform(auth(get("/api/admin/partner"), admin)).andExpect(jsonPath("$.balance").value("1500000.50"));
	}

	@Test
	void catalogRefreshListFilterAndImportThroughApi() throws Exception {
		String admin = adminToken();
		int b = freshBase();
		FAKE.services(catalog(svc(b + 1, "Default", "35", 100, 1000, false), svc(b + 2, "Package", "900", 1, 1, false)));
		mvc.perform(auth(post("/api/admin/partner/catalog/refresh"), admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.outcome").value("OK"))
				.andExpect(jsonPath("$.serviceCount").value(2));

		mvc.perform(auth(get("/api/admin/partner/services").param("q", String.valueOf(b + 1)).param("margin", "30"),
				admin))
				.andExpect(jsonPath("$.total").value(1))
				.andExpect(jsonPath("$.items[0].rate").value("35"))
				.andExpect(jsonPath("$.items[0].costPerUnit").value("0.035"))
				.andExpect(jsonPath("$.items[0].estimatedPrice").value("0.05"))
				.andExpect(jsonPath("$.items[0].sellable").value(true))
				.andExpect(jsonPath("$.items[0].importedCount").value(0));
		mvc.perform(auth(get("/api/admin/partner/services").param("q", String.valueOf(b + 2)), admin))
				.andExpect(jsonPath("$.items[0].sellable").value(false));

		String cat = body(mvc.perform(json(auth(post("/api/admin/catalog/categories"), admin), """
				{"platform":"Facebook","name":"Like bài viết","sortOrder":1,"visible":true}"""))
				.andExpect(status().isCreated()).andReturn());
		Integer catId = JsonPath.read(cat, "$.id");

		String imported = body(mvc.perform(json(auth(post("/api/admin/partner/services/import"), admin), """
				{"serviceIds":["%d","%d"],"categoryId":%d,"marginPercent":30}""".formatted(b + 1, b + 2, catId)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.imported.length()").value(1))
				.andExpect(jsonPath("$.skipped[0].serviceId").value(String.valueOf(b + 2)))
				.andReturn());
		Integer pkgId = JsonPath.read(imported, "$.imported[0].packageId");

		mvc.perform(auth(get("/api/admin/catalog/packages/" + pkgId), admin))
				.andExpect(jsonPath("$.status").value("HIDDEN"))
				.andExpect(jsonPath("$.unitPrice").value("0.05"))
				.andExpect(jsonPath("$.costPerUnit").value("0.035"))
				.andExpect(jsonPath("$.marginPercent").value("42.8"))
				.andExpect(jsonPath("$.categoryName").value("Like bài viết"));

		mvc.perform(auth(post("/api/admin/catalog/packages/" + pkgId + "/activate"), admin))
				.andExpect(jsonPath("$.status").value("ACTIVE"));
		mvc.perform(auth(get("/api/admin/catalog/packages").param("status", "ACTIVE").param("q", String.valueOf(b + 1)),
				admin))
				.andExpect(jsonPath("$.total").value(1));

		mvc.perform(json(auth(put("/api/admin/catalog/packages/" + pkgId), admin), """
				{"name":"Like VIP","unitPrice":"0.07","minQty":100,"maxQty":1000,"sortOrder":0,"tierPrices":{"AGENT":"0.06"}}"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.unitPrice").value("0.07"))
				.andExpect(jsonPath("$.tierPrices.AGENT").value("0.06"))
				.andExpect(jsonPath("$.lowestPrice").value("0.06"));
	}

	@Test
	void customerCannotUsePartnerApi() throws Exception {
		Account a = register();
		mvc.perform(auth(get("/api/admin/partner"), a.token())).andExpect(status().isForbidden());
		mvc.perform(auth(post("/api/admin/partner/catalog/refresh"), a.token())).andExpect(status().isForbidden());
		assertThat(FAKE.requests()).isEmpty();
	}

	@Test
	void adminChangesCustomerTierWithReason() throws Exception {
		Account a = register();
		String admin = adminToken();
		mvc.perform(json(auth(put("/api/admin/users/" + a.id() + "/tier"), admin), "{\"tier\":\"AGENT\",\"reason\":\"\"}"))
				.andExpect(status().isBadRequest());
		mvc.perform(json(auth(put("/api/admin/users/" + a.id() + "/tier"), admin),
				"{\"tier\":\"AGENT\",\"reason\":\"Đại lý mới\"}")).andExpect(status().isOk());
		mvc.perform(auth(get("/api/me"), a.token())).andExpect(jsonPath("$.tier").value("AGENT"));
	}

	@Test
	void alertsAreListed() throws Exception {
		FAKE.respond("services", new Response(500, "x", 0));
		mvc.perform(auth(post("/api/admin/partner/catalog/refresh"), adminToken()))
				.andExpect(jsonPath("$.outcome").value("FAILED"));
		mvc.perform(auth(get("/api/admin/alerts"), adminToken()))
				.andExpect(jsonPath("$.items[0].code").value("catalog_refresh_failed"))
				.andExpect(jsonPath("$.items[0].sent").value(false));
	}
}
