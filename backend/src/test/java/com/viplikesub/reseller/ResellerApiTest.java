package com.viplikesub.reseller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.viplikesub.FakeSmm17.Response;
import com.viplikesub.OrderIntegrationTest;
import com.viplikesub.common.ApiException;
import com.viplikesub.order.Order;
import com.viplikesub.order.OrderStatus;

class ResellerApiTest extends OrderIntegrationTest {

	@Autowired
	ApiKeyService keys;
	@Autowired
	ApiKeyRepository keyRepo;

	@BeforeEach
	void enable() {
		testSettings.set(ApiKeyService.ENABLED, "1");
	}

	@AfterEach
	void disable() {
		testSettings.set(ApiKeyService.ENABLED, "0");
	}

	private String keyFor(Account a) throws Exception {
		keys.setAllowed(adminId(), a.id(), true, "đối tác bán lại");
		return keys.generate(a.id());
	}

	private ResultActions call(String key, String... kv) throws Exception {
		MockHttpServletRequestBuilder b = post("/api/v2").param("key", key);
		for (int i = 0; i < kv.length; i += 2) {
			b.param(kv[i], kv[i + 1]);
		}
		return mvc.perform(b);
	}

	private Long add(String key, Ready r, String link, String... extra) throws Exception {
		String[] base = { "action", "add", "service", r.pkg().getId().toString(), "link", link, "quantity", "1000" };
		String[] all = java.util.stream.Stream.concat(java.util.Arrays.stream(base), java.util.Arrays.stream(extra))
				.toArray(String[]::new);
		String body = body(call(key, all).andExpect(status().isOk()).andReturn());
		return ((Number) JsonPath.read(body, "$.order")).longValue();
	}

	private void expectError(ResultActions r, String message) throws Exception {
		r.andExpect(status().isOk()).andExpect(jsonPath("$.error").value(message));
	}

	private String statusOf(String key, Long id) throws Exception {
		return JsonPath.read(body(call(key, "action", "status", "order", id.toString()).andReturn()), "$.status");
	}

	// ---- Key và quyền ----

	@Test
	void disabledByDefaultInMigrationAndWhenSwitchedOff() throws Exception {
		String key = keyFor(register());
		testSettings.set(ApiKeyService.ENABLED, "0");
		expectError(call(key, "action", "balance"), "API is disabled");
		testSettings.set(ApiKeyService.ENABLED, "");
		expectError(call(key, "action", "balance"), "API is disabled");
	}

	@Test
	void keyNeedsPermissionIsHashedAndReplaceable() throws Exception {
		Account a = register();
		mvc.perform(auth(post("/api/me/api-key"), a.token())).andExpect(status().isForbidden());
		keys.setAllowed(adminId(), a.id(), true, "ok");
		mvc.perform(auth(get("/api/me/api-key"), a.token())).andExpect(jsonPath("$.allowed").value(true))
				.andExpect(jsonPath("$.enabled").value(true)).andExpect(jsonPath("$.hint").isEmpty());
		String k1 = JsonPath.read(body(mvc.perform(auth(post("/api/me/api-key"), a.token())).andReturn()), "$.key");
		assertThat(k1).startsWith("vls_").hasSize(47);
		call(k1, "action", "balance").andExpect(jsonPath("$.balance").value("0.00")).andExpect(jsonPath("$.currency").value("VND"));
		assertThat(jdbc.queryForObject("select key_hash from api_keys where user_id = ?", String.class, a.id()))
				.isEqualTo(ApiKeyService.sha256(k1)).doesNotContain(k1);
		mvc.perform(auth(get("/api/me/api-key"), a.token())).andExpect(jsonPath("$.hint").value(k1.substring(43)))
				.andExpect(jsonPath("$.createdAt").isNotEmpty()).andExpect(jsonPath("$.key").doesNotExist());

		String k2 = keys.generate(a.id());
		assertThat(k2).isNotEqualTo(k1);
		expectError(call(k1, "action", "balance"), "Invalid API key");
		call(" " + k2 + " ", "action", "balance").andExpect(jsonPath("$.balance").exists());
		mvc.perform(auth(delete("/api/me/api-key"), a.token())).andExpect(status().isOk());
		expectError(call(k2, "action", "balance"), "Invalid API key");
		keys.revoke(a.id()); // không có key: không lỗi
		mvc.perform(get("/api/me/api-key")).andExpect(status().isUnauthorized());
	}

	@Test
	void lockDenyAndRevokeTakeEffectImmediately() throws Exception {
		Account a = register();
		String key = keyFor(a);
		String admin = adminToken();
		String base = "/api/admin/users/" + a.id();
		mvc.perform(auth(json(post(base + "/lock"), "{\"reason\":\"x\"}"), admin)).andExpect(status().isOk());
		expectError(call(key, "action", "balance"), "Invalid API key");
		mvc.perform(auth(json(post(base + "/unlock"), "{\"reason\":\"x\"}"), admin)).andExpect(status().isOk());
		call(key, "action", "balance").andExpect(jsonPath("$.balance").exists());

		keys.setAllowed(adminId(), a.id(), false, "dừng");
		assertThat(keyRepo.findByUserId(a.id())).isEmpty();
		expectError(call(key, "action", "balance"), "Invalid API key");
		keys.setAllowed(adminId(), a.id(), true, "cấp lại");
		expectError(call(key, "action", "balance"), "Invalid API key"); // key cũ không sống lại

		String k2 = keys.generate(a.id());
		mvc.perform(auth(json(post("/api/admin/reseller/users/" + a.id() + "/revoke-key"), "{\"reason\":\"lộ key\"}"), admin))
				.andExpect(status().isOk());
		expectError(call(k2, "action", "balance"), "Invalid API key");
		assertThatThrownBy(() -> keys.revokeByAdmin(adminId(), a.id(), "x"))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("no_key"));
		assertThat(jdbc.queryForList("select action from audit_log where target_type = 'user' and target_id = ? and action like 'API%' order by id",
				String.class, a.id().toString())).containsExactly("API_ALLOW", "API_DENY", "API_ALLOW", "API_KEY_REVOKE");
		assertThat(jdbc.queryForList("select reason from audit_log where target_type = 'user' and target_id = ? and action like 'API%' order by id",
				String.class, a.id().toString())).containsExactly("đối tác bán lại", "dừng", "cấp lại", "lộ key");
	}

	@Test
	void adminEndpointsNeedReasonRoleAndAudit() throws Exception {
		Account a = register();
		String admin = adminToken();
		String access = "/api/admin/reseller/users/" + a.id() + "/access";
		mvc.perform(auth(json(put(access), "{\"value\":true,\"reason\":\"x\"}"), a.token())).andExpect(status().isForbidden());
		mvc.perform(auth(json(put(access), "{\"value\":true,\"reason\":\" \"}"), admin)).andExpect(status().isBadRequest());
		mvc.perform(auth(json(put(access), "{\"value\":true}"), admin)).andExpect(status().isBadRequest());
		mvc.perform(auth(json(put(access), "{\"value\":true,\"reason\":\"%s\"}".formatted("x".repeat(501))), admin))
				.andExpect(status().isBadRequest());
		mvc.perform(auth(json(put(access), "{\"value\":false,\"reason\":\"x\"}"), admin)).andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("Khách chưa có quyền API"));
		mvc.perform(auth(json(put(access), "{\"value\":true,\"reason\":\"%s\"}".formatted("x".repeat(500))), admin))
				.andExpect(status().isOk());
		mvc.perform(auth(json(put(access), "{\"value\":true,\"reason\":\"x\"}"), admin)).andExpect(status().isConflict());
		String key = keys.generate(a.id());
		mvc.perform(auth(get("/api/admin/users").param("q", a.username()), admin))
				.andExpect(jsonPath("$.items[0].apiAllowed").value(true))
				.andExpect(jsonPath("$.items[0].apiKeyHint").value(key.substring(43)));
		mvc.perform(auth(json(put("/api/admin/reseller/users/" + adminId() + "/access"), "{\"value\":true,\"reason\":\"x\"}"), admin))
				.andExpect(status().isNotFound());

		Long before = jdbc.queryForObject("select coalesce(max(id), 0) from audit_log", Long.class);
		mvc.perform(auth(json(put("/api/admin/reseller"), "{\"value\":true,\"reason\":\"x\"}"), admin)).andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("API đang bật"));
		mvc.perform(auth(json(put("/api/admin/reseller"), "{\"value\":false,\"reason\":\"bảo trì\"}"), admin))
				.andExpect(jsonPath("$.enabled").value(false));
		mvc.perform(auth(json(put("/api/admin/reseller"), "{\"value\":false,\"reason\":\"x\"}"), admin)).andExpect(status().isConflict());
		mvc.perform(auth(json(put("/api/admin/reseller"), "{\"value\":true,\"reason\":\"bật lại\"}"), admin))
				.andExpect(jsonPath("$.enabled").value(true));
		mvc.perform(auth(get("/api/admin/reseller"), admin)).andExpect(jsonPath("$.enabled").value(true));
		assertThat(jdbc.queryForList("select action from audit_log where target_id = 'api.enabled' and id > ? order by id", String.class, before))
				.containsExactly("API_DISABLE", "API_ENABLE");
	}

	@Test
	void onlyPostBodyIsAccepted() throws Exception {
		String key = keyFor(register());
		mvc.perform(post("/api/v2?key=" + key + "&action=balance")).andExpect(status().isBadRequest());
		mvc.perform(get("/api/v2").param("key", key)).andExpect(status().isUnauthorized());
		expectError(mvc.perform(post("/api/v2")), "Invalid API key");
		expectError(call(" ", "action", "balance"), "Invalid API key");
		expectError(call(key), "Incorrect request");
		expectError(call(key, "action", "cancel"), "Incorrect request");
		mvc.perform(auth(get("/api/v2/khong-co"), adminToken())).andExpect(status().isNotFound());
	}

	@Test
	void rateLimitPerUserAndPerMinute() throws Exception {
		AtomicLong now = new AtomicLong(0);
		RateLimiter l = new RateLimiter(now::get);
		for (int i = 0; i < RateLimiter.PER_MINUTE; i++) {
			assertThat(l.allow("a")).isTrue();
		}
		assertThat(l.allow("a")).isFalse();
		assertThat(l.allow("b")).isTrue();
		now.set(59_999);
		assertThat(l.allow("a")).isFalse();
		now.set(60_000);
		assertThat(l.allow("a")).isTrue();

		String key = keyFor(register());
		int last = 200;
		for (int i = 0; i < 121 && last == 200; i++) { // có thể rơi vào ranh giới phút
			last = call(key, "action", "balance").andReturn().getResponse().getStatus();
		}
		assertThat(last).isEqualTo(429);
		call(keyFor(register()), "action", "balance").andExpect(status().isOk());

		// Key sai: giới hạn theo IP, không chặn IP khác.
		last = 200;
		for (int i = 0; i < 121 && last == 200; i++) {
			last = fromIp("10.9.9.1");
		}
		assertThat(last).isEqualTo(429);
		assertThat(fromIp("10.9.9.2")).isEqualTo(200);
	}

	private int fromIp(String ip) throws Exception {
		return mvc.perform(post("/api/v2").param("key", "sai").with(q -> {
			q.setRemoteAddr(ip);
			return q;
		})).andReturn().getResponse().getStatus();
	}

	// ---- Dịch vụ, đặt đơn ----

	@Test
	void servicesShowWebIdsTierPricesAndNoPartnerData() throws Exception {
		Ready r = ready("0", "Default", "35", 100, 100000, true);
		Account a = r.customer();
		String key = keyFor(a);
		String at = "$[?(@.service==" + r.pkg().getId() + ")]";
		ResultActions res = call(key, "action", "services").andExpect(status().isOk())
				.andExpect(jsonPath(at + ".rate").value("50.00")).andExpect(jsonPath(at + ".min").value("100"))
				.andExpect(jsonPath(at + ".max").value("100000")).andExpect(jsonPath(at + ".type").value("Default"))
				.andExpect(jsonPath(at + ".refill").value(true)).andExpect(jsonPath(at + ".cancel").value(false));
		String name = ((net.minidev.json.JSONArray) JsonPath.read(body(res.andReturn()), at + ".name")).getFirst().toString();
		String product = jdbc.queryForObject("select name from products where id = ?", String.class, r.pkg().getProductId());
		assertThat(name).isEqualTo(product.equals(r.pkg().getName()) ? product : product + " - " + r.pkg().getName());
		assertThat(body(res.andReturn())).doesNotContain("partner", "smm17", "cost");
		packageAdmin.update(adminId(), r.pkg().getId(), new com.viplikesub.catalog.PackageAdminService.PackageUpdate(
				r.pkg().getName(), d("0.05"), 100, 100000, 0, java.util.Map.of(com.viplikesub.user.Tier.AGENT, d("0.0425"))));
		jdbc.update("update users set tier = 'AGENT' where id = ?", a.id());
		call(key, "action", "services").andExpect(jsonPath(at + ".rate").value("42.50"));
		// Danh mục mới không còn gói cũ → gói cũ tự ngừng bán, không còn trong services.
		Ready cc = ready("0", "Custom Comments", "35", 1, 50, false);
		call(key, "action", "services").andExpect(jsonPath(at).isEmpty())
				.andExpect(jsonPath("$[?(@.service==" + cc.pkg().getId() + ")].type").value(hasItem("Custom Comments")));
	}

	@Test
	void addChargesWalletOnceAndFollowsNormalFlow() throws Exception {
		Ready r = ready("100");
		String key = keyFor(r.customer());
		String link = link();
		Long id = add(key, r, link);
		assertThat(balance(r.customer())).isEqualByComparingTo("50");
		assertThat(statusOf(key, id)).isEqualTo("Pending");
		call(key, "action", "status", "order", id.toString()).andExpect(jsonPath("$.charge").value("50.00"))
				.andExpect(jsonPath("$.remains").value("1000")).andExpect(jsonPath("$.start_count").value("0"))
				.andExpect(jsonPath("$.currency").value("VND"));
		submitWorker.runOnce();
		assertThat(FAKE.addRequests(link)).hasSize(1);
		assertThat(statusOf(key, id)).isEqualTo("In progress");
		add(key, r, link());
		expectError(call(key, "action", "add", "service", r.pkg().getId().toString(), "link", link(), "quantity", "1000"),
				"Not enough funds on balance");
		assertThat(balance(r.customer())).isEqualByComparingTo("0");
		submitWorker.runOnce();
	}

	@Test
	void addNormalizesYoutubeShortLink() throws Exception {
		Ready r = ready("100");
		String key = keyFor(r.customer());
		String id = "ap" + String.format("%09d", System.nanoTime() % 1_000_000_000L);
		Long orderId = add(key, r, "https://youtu.be/" + id + "?si=xyz");
		String watch = "https://www.youtube.com/watch?v=" + id;
		assertThat(orders.findById(orderId).orElseThrow().getLink()).isEqualTo(watch);
		submitWorker.runOnce();
		assertThat(FAKE.addRequests(watch)).hasSize(1);
	}

	@Test
	void addValidation() throws Exception {
		Ready r = ready("1000");
		String key = keyFor(r.customer());
		String s = r.pkg().getId().toString();
		expectError(call(key, "action", "add", "link", link(), "quantity", "1000"), "Incorrect service ID");
		expectError(call(key, "action", "add", "service", "abc", "link", link(), "quantity", "1000"), "Incorrect service ID");
		expectError(call(key, "action", "add", "service", "999999999", "link", link(), "quantity", "1000"), "Incorrect service ID");
		expectError(call(key, "action", "add", "service", s, "quantity", "1000"), "Incorrect link");
		expectError(call(key, "action", "add", "service", s, "link", link()), "Incorrect quantity");
		expectError(call(key, "action", "add", "service", s, "link", link(), "quantity", " "), "Incorrect quantity");
		expectError(call(key, "action", "add", "service", s, "link", link(), "quantity", "-5"), "Incorrect quantity");
		expectError(call(key, "action", "add", "service", s, "link", link(), "quantity", "99"), "Incorrect quantity");
		expectError(call(key, "action", "add", "service", s, "link", link(), "quantity", "1000", "comments", "a"), "Incorrect comments");
		expectError(call(key, "action", "add", "service", s, "link", link(), "quantity", "1000", "request_id", "a b"), "Incorrect request_id");
		expectError(call(key, "action", "add", "service", s, "link", link(), "quantity", "1000", "request_id", "a".repeat(65)), "Incorrect request_id");
		testSettings.set("partner.balance_at", "");
		expectError(call(key, "action", "add", "service", s, "link", link(), "quantity", "1000"), "Service is temporarily unavailable");
		partnerStatus.check();
		assertThat(balance(r.customer())).isEqualByComparingTo("1000");
	}

	@Test
	void requestIdReturnsSameOrderOnlyForSameDataAndSameCustomer() throws Exception {
		Ready r = ready("1000");
		String key = keyFor(r.customer());
		String link = link();
		Long id = add(key, r, link, "request_id", "don-1");
		assertThat(add(key, r, " " + link + " ", "request_id", "don-1")).isEqualTo(id);
		assertThat(balance(r.customer())).isEqualByComparingTo("950");
		String s = r.pkg().getId().toString();
		String used = "request_id already used with different data";
		expectError(call(key, "action", "add", "service", s, "link", link(), "quantity", "1000", "request_id", "don-1"), used);
		expectError(call(key, "action", "add", "service", s, "quantity", "1000", "request_id", "don-1"), used);
		expectError(call(key, "action", "add", "service", s, "link", link, "quantity", "1001", "request_id", "don-1"), used);
		expectError(call(key, "action", "add", "service", s, "link", link, "request_id", "don-1"), used);
		expectError(call(key, "action", "add", "service", "1" + s, "link", link, "quantity", "1000", "request_id", "don-1"), used);
		// Phân biệt hoa / thường, và theo từng khách.
		assertThat(add(key, r, link, "request_id", "DON-1")).isNotEqualTo(id);
		Account other = register();
		wallet.apply(other.id(), com.viplikesub.wallet.TxType.ADMIN_CREDIT, d("1000"), "nạp test", null, null, null);
		assertThat(add(keyFor(other), r, link, "request_id", "don-1")).isNotEqualTo(id);
		// Không có request_id: mỗi lần gọi là 1 đơn.
		assertThat(add(key, r, link)).isNotEqualTo(add(key, r, link, "request_id", " "));
		assertThat(balance(r.customer())).isEqualByComparingTo("800");
	}

	@Test
	void customCommentsWithRequestId() throws Exception {
		Ready r = ready("1000", "Custom Comments", "35", 1, 50, false);
		String key = keyFor(r.customer());
		String link = link();
		String[] base = { "action", "add", "service", r.pkg().getId().toString(), "link", link, "request_id", "cc", "comments" };
		String[] a = java.util.Arrays.copyOf(base, 10);
		a[9] = "hay\r\nđẹp";
		String b1 = body(call(key, a).andReturn());
		assertThat(body(call(key, a).andReturn())).isEqualTo(b1);
		Long id = ((Number) JsonPath.read(b1, "$.order")).longValue();
		assertThat(orders.findById(id).orElseThrow().getQuantity()).isEqualTo(2);
		a[9] = "khác\nđẹp";
		expectError(call(key, a), "request_id already used with different data");
	}

	@Test
	void concurrentSameRequestIdCreatesOneOrderAndChargesOnce() throws Exception {
		Ready r = ready("1000");
		String key = keyFor(r.customer());
		String link = link();
		int n = 6;
		CyclicBarrier barrier = new CyclicBarrier(n);
		Callable<Long> job = () -> {
			barrier.await();
			return add(key, r, link, "request_id", "song-song");
		};
		try (var pool = Executors.newFixedThreadPool(n)) {
			List<Future<Long>> fs = pool.invokeAll(Collections.nCopies(n, job));
			Long first = fs.getFirst().get();
			for (Future<Long> f : fs) {
				assertThat(f.get()).isEqualTo(first);
			}
		}
		assertThat(balance(r.customer())).isEqualByComparingTo("950");
		submitWorker.runOnce();
		assertThat(FAKE.addRequests(link)).hasSize(1);
	}

	// ---- Trạng thái, bảo hành ----

	@Test
	void statusMappingChargeAndOwnership() throws Exception {
		Ready r = ready("1000");
		String key = keyFor(r.customer());
		Long partial = add(key, r, link());
		Long canceled = add(key, r, link());
		Long done = add(key, r, link());
		submitWorker.runOnce();
		FAKE.status(submissions.findByOrderId(partial).orElseThrow().getPartnerOrderId(), "Partial", 400);
		FAKE.status(submissions.findByOrderId(canceled).orElseThrow().getPartnerOrderId(), "Canceled", 1000);
		FAKE.status(submissions.findByOrderId(done).orElseThrow().getPartnerOrderId(), "Completed", 0);
		syncWorker.runOnce();
		String foreign = String.valueOf(place(ready("1000"), link(), 1000).getId());
		call(key, "action", "status", "orders", partial + ", " + canceled + "," + done + "," + foreign + ",x")
				.andExpect(jsonPath("$." + partial + ".status").value("Partial"))
				.andExpect(jsonPath("$." + partial + ".charge").value("30.00"))
				.andExpect(jsonPath("$." + partial + ".remains").value("400"))
				.andExpect(jsonPath("$." + partial + ".start_count").value("100"))
				.andExpect(jsonPath("$." + canceled + ".status").value("Canceled"))
				.andExpect(jsonPath("$." + canceled + ".charge").value("0.00"))
				.andExpect(jsonPath("$." + done + ".status").value("Completed"))
				.andExpect(jsonPath("$." + done + ".remains").value("0"))
				.andExpect(jsonPath("$." + foreign + ".error").value("Incorrect order ID"))
				.andExpect(jsonPath("$.x.error").value("Incorrect order ID"));
		jdbc.update("update orders set remains = null where id = ?", done);
		call(key, "action", "status", "order", done.toString()).andExpect(jsonPath("$.remains").value("0"));
		expectError(call(key, "action", "status", "order", foreign), "Incorrect order ID");
		expectError(call(key, "action", "status"), "Incorrect order ID");
		expectError(call(key, "action", "status", "orders", ids(101)), "Maximum 100 IDs per request");
		call(key, "action", "status", "orders", ids(100)).andExpect(jsonPath("$.error").doesNotExist());
		assertThat(ResellerService.statusName(OrderStatus.NEEDS_REVIEW)).isEqualTo("Processing");
		assertThat(ResellerService.statusName(OrderStatus.REJECTED)).isEqualTo("Canceled");
	}

	private static String ids(int n) {
		return IntStream.range(0, n).mapToObj(i -> "9999990" + i).collect(Collectors.joining(","));
	}

	@Test
	void refillUsesWebFlowAndHidesPartner() throws Exception {
		Ready r = ready("1000", "Default", "35", 100, 100000, true);
		String key = keyFor(r.customer());
		Long id = add(key, r, link());
		expectError(call(key, "action", "refill", "order", id.toString()), "Refill is not available for this order");
		submitWorker.runOnce();
		FAKE.status(submissions.findByOrderId(id).orElseThrow().getPartnerOrderId(), "Completed", 0);
		syncWorker.runOnce();
		String body = body(call(key, "action", "refill", "order", id.toString()).andExpect(status().isOk()).andReturn());
		String rid = String.valueOf((Object) JsonPath.read(body, "$.refill"));
		call(key, "action", "refill_status", "refill", rid).andExpect(jsonPath("$.status").value("Pending"));
		jdbc.update("update refill_requests set partner_status = 'smm17 lạ' where id = ?", Long.valueOf(rid));
		call(key, "action", "refill_status", "refill", rid).andExpect(jsonPath("$.status").value("Pending"));
		jdbc.update("update refill_requests set partner_status = 'Completed' where id = ?", Long.valueOf(rid));
		call(key, "action", "refill_status", "refills", rid + ",77777777,x")
				.andExpect(jsonPath("$.length()").value(3))
				.andExpect(jsonPath("$[0].refill").value(Integer.valueOf(rid))).andExpect(jsonPath("$[0].status").value("Completed"))
				.andExpect(jsonPath("$[1].refill").value(77777777)).andExpect(jsonPath("$[1].status.error").value("Incorrect refill ID"))
				.andExpect(jsonPath("$[2].refill").value("x")).andExpect(jsonPath("$[2].status.error").value("Incorrect refill ID"));
		for (String[] st : new String[][] { { "REJECTED", "Rejected" }, { "FAILED", "Error" }, { "REQUESTED", "Pending" } }) {
			jdbc.update("update refill_requests set state = ? where id = ?", st[0], Long.valueOf(rid));
			call(key, "action", "refill_status", "refill", rid).andExpect(jsonPath("$.status").value(st[1]));
		}
		String stranger = keyFor(register());
		expectError(call(stranger, "action", "refill_status", "refill", rid), "Incorrect refill ID");
		expectError(call(stranger, "action", "refill", "order", id.toString()), "Incorrect order ID");
		expectError(call(key, "action", "refill"), "Incorrect order ID");
		expectError(call(key, "action", "refill_status"), "Incorrect refill ID");
	}

	@Test
	void multipleRefillIsolatesErrorsAndLimitsBatch() throws Exception {
		Ready r = ready("1000", "Default", "35", 100, 100000, true);
		String key = keyFor(r.customer());
		Long ok = add(key, r, link());
		Long ok2 = add(key, r, link());
		submitWorker.runOnce();
		for (Long o : List.of(ok, ok2)) {
			FAKE.status(submissions.findByOrderId(o).orElseThrow().getPartnerOrderId(), "Completed", 0);
		}
		syncWorker.runOnce();
		Long running = add(key, r, link());
		String pid = submissions.findByOrderId(ok).orElseThrow().getPartnerOrderId();
		Account other = register();
		String stranger = keyFor(other);
		call(stranger, "action", "refill", "orders", ok.toString())
				.andExpect(jsonPath("$[0].refill.error").value("Incorrect order ID"));
		call(key, "action", "refill", "orders", running + "," + ok + ",x, " + ok + "," + ok2).andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(4))
				.andExpect(jsonPath("$[0].order").value(running.intValue()))
				.andExpect(jsonPath("$[0].refill.error").value("Refill is not available for this order"))
				.andExpect(jsonPath("$[1].order").value(ok.intValue())).andExpect(jsonPath("$[1].refill").isNumber())
				.andExpect(jsonPath("$[2].order").value("x")).andExpect(jsonPath("$[2].refill.error").value("Incorrect order ID"))
				.andExpect(jsonPath("$[3].refill").isNumber());
		// Mã lặp chỉ gọi đối tác một lần.
		assertThat(FAKE.countAction("refill", "order", pid)).isEqualTo(1);
		expectError(call(key, "action", "refill", "orders", ids(11)), "Maximum 10 IDs per request");
		call(key, "action", "refill", "orders", ids(10)).andExpect(jsonPath("$.length()").value(10));
		expectError(call(key, "action", "refill", "orders", " , "), "Incorrect order ID");
		expectError(call(key, "action", "refill_status", "refills", ids(101)), "Maximum 100 IDs per request");
	}

	@Test
	void refillFailureIsReportedAsError() throws Exception {
		Ready r = ready("1000", "Default", "35", 100, 100000, true);
		String key = keyFor(r.customer());
		Long id = add(key, r, link());
		submitWorker.runOnce();
		FAKE.status(submissions.findByOrderId(id).orElseThrow().getPartnerOrderId(), "Completed", 0);
		syncWorker.runOnce();
		FAKE.respond("refill", new Response(500, "smm17 down", 0));
		expectError(call(key, "action", "refill", "order", id.toString()), "Refill is not available, try again later");
		Order o = orders.findById(id).orElseThrow();
		assertThat(o.getStatus()).isEqualTo(OrderStatus.COMPLETED);
	}

	@Test
	void unexpectedFieldErrorsStayGeneric() {
		assertThat(ResellerService.message(ApiException.field("note", "x"))).isEqualTo("Incorrect request");
		assertThat(ResellerService.message(ApiException.notFound("Không tìm thấy ví"))).isEqualTo("Không tìm thấy ví");
	}
}
