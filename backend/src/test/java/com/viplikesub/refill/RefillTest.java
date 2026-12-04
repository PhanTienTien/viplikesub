package com.viplikesub.refill;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import com.viplikesub.FakeSmm17;
import com.viplikesub.FakeSmm17.Response;
import com.viplikesub.OrderIntegrationTest;
import com.viplikesub.common.ApiException;
import com.viplikesub.order.Order;
import com.viplikesub.order.OrderStatus;
import com.viplikesub.partner.Smm17Client;

class RefillTest extends OrderIntegrationTest {

	@Autowired
	RefillService refillService;

	@Autowired
	RefillSyncWorker refillSync;

	@Autowired
	RefillRequestRepository refillRequests;

	@Autowired
	Smm17Client client;

	@Autowired
	TransactionTemplate tx;

	private Ready refillable() throws Exception {
		return ready("100000", "Default", "35", 100, 100000, true);
	}

	/** Đơn đã gửi và được đối tác báo hoàn thành (hoặc trạng thái khác). */
	private Order finished(Ready r, String partnerStatus, long remains) {
		Order o = place(r, link(), 1000);
		submitWorker.runOnce();
		FAKE.status(submission(o).getPartnerOrderId(), partnerStatus, remains);
		syncWorker.runOnce();
		return order(o);
	}

	private String pid(Order o) {
		return submission(o).getPartnerOrderId();
	}

	private void ageLatestRefill(Order o, long minutes) {
		jdbc.update("update refill_requests set created_at = ? where order_id = ?",
				LocalDateTime.now(ZoneOffset.UTC).minusMinutes(minutes), o.getId());
	}

	private void assertUnavailable(Ready r, Order o) {
		assertThatThrownBy(() -> refillService.request(r.customer().id(), o.getId()))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("refill_unavailable"));
	}

	@Test
	void completedRefillableOrderSubmitsWithoutTouchingWallet() throws Exception {
		Ready r = refillable();
		Order o = finished(r, "Completed", 0);
		assertThat(o.getStatus()).isEqualTo(OrderStatus.COMPLETED);
		var before = balance(r.customer());
		long ledgerBefore = ledger.countByUserId(r.customer().id());

		RefillRequest req = refillService.request(r.customer().id(), o.getId());
		assertThat(req.getState()).isEqualTo(RefillRequest.State.SUBMITTED);
		assertThat(req.getPartnerRefillId()).isNotBlank();
		assertThat(FAKE.countAction("refill", "order", pid(o))).isEqualTo(1);
		assertThat(balance(r.customer())).isEqualByComparingTo(before);
		assertThat(ledger.countByUserId(r.customer().id())).isEqualTo(ledgerBefore);

		// Trong 24 giờ: không được bảo hành tiếp.
		assertUnavailable(r, o);
		ageLatestRefill(o, 23 * 60);
		assertUnavailable(r, o);
		ageLatestRefill(o, 24 * 60 + 1);
		assertThat(refillService.request(r.customer().id(), o.getId()).getState()).isEqualTo(RefillRequest.State.SUBMITTED);
		assertThat(FAKE.countAction("refill", "order", pid(o))).isEqualTo(2);
	}

	@Test
	void partialOrdersAreRefillableToo() throws Exception {
		Ready r = refillable();
		Order o = finished(r, "Partial", 100);
		assertThat(o.getStatus()).isEqualTo(OrderStatus.PARTIAL);
		assertThat(refillService.request(r.customer().id(), o.getId()).getState()).isEqualTo(RefillRequest.State.SUBMITTED);
	}

	@Test
	void ineligibleOrdersAreRefusedWithoutNetwork() throws Exception {
		Ready noRefill = ready("100000"); // dịch vụ không có bảo hành
		Order a = finished(noRefill, "Completed", 0);
		Ready r = refillable();
		Order running = place(r, link(), 1000);
		submitWorker.runOnce(); // đang chạy
		Order canceled = finished(r, "Canceled", 1000);
		Order queued = place(r, link(), 1000);
		FAKE.reset();

		assertUnavailable(noRefill, a);
		assertUnavailable(r, order(running));
		assertUnavailable(r, canceled);
		assertThatThrownBy(() -> refillService.request(r.customer().id(), queued.getId())).isInstanceOf(ApiException.class);
		// Đơn của người khác.
		Order mine = finished(r, "Completed", 0);
		FAKE.reset();
		assertThatThrownBy(() -> refillService.request(noRefill.customer().id(), mine.getId()))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("not_found"));
		assertThat(FAKE.requests().stream().filter(q -> "refill".equals(q.get("action")))).isEmpty();
	}

	@Test
	void rejectedOrFailedRefillDoesNotLockOrderAndAllowsRetryAfterTenMinutes() throws Exception {
		Ready r = refillable();
		Order o = finished(r, "Completed", 0);
		var before = balance(r.customer());

		FAKE.respond("refill", Response.json("{\"error\":\"Refill not available " + FakeSmm17.KEY + "\"}"));
		RefillRequest rej = refillService.request(r.customer().id(), o.getId());
		assertThat(rej.getState()).isEqualTo(RefillRequest.State.REJECTED);
		assertThat(rej.getError()).contains("Refill not available").doesNotContain(FakeSmm17.KEY);
		assertUnavailable(r, o);
		ageLatestRefill(o, 11);

		FAKE.respond("refill", new Response(500, "down", 0));
		assertThat(refillService.request(r.customer().id(), o.getId()).getState()).isEqualTo(RefillRequest.State.FAILED);
		ageLatestRefill(o, 11);
		FAKE.respond("refill", new Response(200, "{\"refill\":1}", 4000)); // timeout
		assertThat(refillService.request(r.customer().id(), o.getId()).getState()).isEqualTo(RefillRequest.State.FAILED);
		ageLatestRefill(o, 11);
		FAKE.respond("refill", Response.json("{\"ok\":true}")); // thiếu mã
		assertThat(refillService.request(r.customer().id(), o.getId()).getState()).isEqualTo(RefillRequest.State.FAILED);

		ageLatestRefill(o, 11);
		FAKE.reset();
		assertThat(refillService.request(r.customer().id(), o.getId()).getState()).isEqualTo(RefillRequest.State.SUBMITTED);
		assertThat(order(o).getStatus()).isEqualTo(OrderStatus.COMPLETED);
		assertThat(balance(r.customer())).isEqualByComparingTo(before);
	}

	@Test
	void concurrentRequestsCallPartnerOnce() throws Exception {
		Ready r = refillable();
		Order o = finished(r, "Completed", 0);
		FAKE.respond("refill", new Response(200, "{\"refill\":424242}", 300)); // chậm để chồng lên nhau
		ExecutorService pool = Executors.newFixedThreadPool(4);
		CountDownLatch go = new CountDownLatch(1);
		List<Future<Object>> fs = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			fs.add(pool.submit(() -> {
				go.await();
				try {
					return refillService.request(r.customer().id(), o.getId());
				} catch (ApiException e) {
					return e;
				}
			}));
		}
		go.countDown();
		int ok = 0;
		for (Future<Object> f : fs) {
			if (f.get(30, TimeUnit.SECONDS) instanceof RefillRequest) {
				ok++;
			}
		}
		pool.shutdown();
		assertThat(ok).isEqualTo(1);
		assertThat(FAKE.countAction("refill", "order", pid(o))).isEqualTo(1);
		assertThat(refillRequests.countByOrderId(o.getId())).isEqualTo(1);
	}

	@Test
	void refillStatusReadsArrayAndObjectResponses() {
		FAKE.respond("refill_status", Response.json("""
				["rác", {"refill":1,"status":"Completed"}, {"refill":"2","status":"Rejected"},
				 {"refill":3,"status":{"error":"Incorrect refill ID"}}, {"refill":4,"error":"x","status":"Completed"},
				 {"status":"Completed"}, {"refill":99,"status":"Completed"}]"""));
		var arr = client.refillStatus(List.of("1", "2", "3", "4", "5"));
		assertThat(arr).containsOnlyKeys("1", "2", "3", "4", "5").containsEntry("1", "Completed").containsEntry("2", "Rejected")
				.containsEntry("3", null).containsEntry("4", null).containsEntry("5", null);

		FAKE.respond("refill_status", Response.json("{\"1\":{\"status\":\"Completed\"},\"2\":\"Pending\",\"3\":{\"error\":\"x\"}}"));
		assertThat(client.refillStatus(List.of("1", "2", "3"))).containsEntry("1", "Completed").containsEntry("2", "Pending")
				.containsEntry("3", null);
	}

	@Test
	void refillStatusSyncUsesBatchAndBatchFailureChangesNothing() throws Exception {
		Ready r = refillable();
		Order a = finished(r, "Completed", 0);
		Order b = finished(r, "Completed", 0);
		RefillRequest ra = refillService.request(r.customer().id(), a.getId());
		RefillRequest rb = refillService.request(r.customer().id(), b.getId());
		FAKE.refillStatus(ra.getPartnerRefillId(), "Completed");
		FAKE.refillStatus(rb.getPartnerRefillId(), "In progress");
		refillSync.runOnce();
		assertThat(refillRequests.findById(ra.getId()).orElseThrow().getPartnerStatus()).isEqualTo("Completed");
		assertThat(refillRequests.findById(rb.getId()).orElseThrow().getPartnerStatus()).isEqualTo("In progress");
		var req = FAKE.requests().stream().filter(q -> "refill_status".equals(q.get("action"))).toList();
		assertThat(req.getLast().get("refills")).contains(ra.getPartnerRefillId()).contains(",");

		FAKE.respond("refill_status", new Response(500, "down", 0));
		refillSync.runOnce();
		assertThat(refillRequests.findById(rb.getId()).orElseThrow().getPartnerStatus()).isEqualTo("In progress");
	}

	@Test
	void clientRefusesInsideTransaction() {
		assertThatThrownBy(() -> tx.executeWithoutResult(s -> client.refill("1")))
				.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void customerApiShowsRefillAvailabilityAndHidesPartnerWord() throws Exception {
		Ready r = refillable();
		Order o = finished(r, "Completed", 0);
		String token = login(r.customer().username(), r.customer().password());
		mvc.perform(auth(get("/api/orders/" + o.getId()), token))
				.andExpect(jsonPath("$.refillSupported").value(true))
				.andExpect(jsonPath("$.refillAvailable").value(true));
		FAKE.respond("refill", Response.json("{\"error\":\"Not allowed yet\"}"));
		String res = body(mvc.perform(auth(post("/api/orders/" + o.getId() + "/refill"), token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.lastRefill.state").value("REJECTED"))
				.andExpect(jsonPath("$.refillAvailable").value(false))
				.andReturn());
		assertThat(res).contains("Not allowed yet").doesNotContainIgnoringCase("đối tác").doesNotContainIgnoringCase("smm17");
		// Gọi lại ngay: bị chặn với lý do chờ.
		mvc.perform(auth(post("/api/orders/" + o.getId() + "/refill"), token)).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error").value("refill_unavailable"));
		// Admin xem được danh sách.
		mvc.perform(auth(get("/api/admin/refills").param("state", "REJECTED"), adminToken()))
				.andExpect(jsonPath("$.items[0].state").value("REJECTED"));
	}
}
