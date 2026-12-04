package com.viplikesub.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.viplikesub.FakeSmm17;
import com.viplikesub.FakeSmm17.Response;
import com.viplikesub.OrderIntegrationTest;
import com.viplikesub.alert.Alert;
import com.viplikesub.alert.AlertRepository;

/** Mọi nhánh phân loại kết quả gửi + chống gửi trùng. */
class SubmitWorkerTest extends OrderIntegrationTest {

	@Autowired
	AlertRepository alertRepo;

	/** Tin Telegram "đơn mới" của đúng đơn này. */
	private List<String> notices(Order o) {
		return alertRepo.findByCodeOrderByIdAsc(Alert.ORDER_NEW).stream()
				.filter(a -> a.getLevel() == Alert.Level.INFO)
				.map(Alert::getMessage)
				.filter(m -> m.startsWith("Đơn mới #" + o.getId() + " "))
				.toList();
	}

	@Test
	void sentStoresPartnerIdAndSendsOnlyAllowedParams() throws Exception {
		Ready r = ready("100000");
		String link = link();
		Order o = orderService.place(r.customer().id(), r.pkg().getId(), link, 1000L, "GHI-CHU-BI-MAT", null);
		FAKE.reset();
		submitWorker.runOnce();

		assertThat(order(o).getStatus()).isEqualTo(OrderStatus.PROCESSING);
		Submission s = submission(o);
		assertThat(s.getState()).isEqualTo(SubmissionState.SENT);
		assertThat(s.getPartnerOrderId()).isNotBlank();
		assertThat(s.getAttempts()).isEqualTo(1);
		var reqs = FAKE.addRequests(link);
		assertThat(reqs).hasSize(1);
		assertThat(reqs.getFirst().keySet()).containsExactlyInAnyOrder("key", "action", "service", "link", "quantity");
		assertThat(reqs.getFirst()).containsEntry("service", r.pkg().getPartnerServiceId())
				.containsEntry("quantity", "1000");
		assertThat(reqs.getFirst().values()).noneMatch(v -> v.contains("GHI-CHU-BI-MAT"));

		submitWorker.runOnce(); // không gửi lại
		assertThat(FAKE.addRequests(link)).hasSize(1);

		// Đúng 1 tin "đơn mới" với đủ thông tin cho admin.
		Order saved = order(o);
		assertThat(notices(o)).singleElement().satisfies(m -> assertThat(m)
				.contains("Đã gửi, mã smm17 " + s.getPartnerOrderId())
				.contains("Khách: " + r.customer().username())
				.contains("dịch vụ smm17 " + r.pkg().getPartnerServiceId())
				.contains("Link: " + link)
				.contains("Số lượng: 1.000")
				.contains("Tiền: " + OrderNotice.vnd(saved.getTotal()))
				.contains("Ghi chú khách: GHI-CHU-BI-MAT")
				.doesNotContain("qua API bán lại"));
	}

	@Test
	void explicitErrorRejectsAndRefundsInFull() throws Exception {
		Ready r = ready("100000");
		Order o = place(r, link(), 1000);
		FAKE.respond("add", Response.json("{\"error\":\"Link is invalid " + FakeSmm17.KEY + "\"}"));
		submitWorker.runOnce();

		assertThat(order(o).getStatus()).isEqualTo(OrderStatus.REJECTED);
		assertThat(submission(o).getState()).isEqualTo(SubmissionState.REJECTED);
		assertThat(submission(o).getLastError()).contains("Link is invalid").doesNotContain(FakeSmm17.KEY);
		assertThat(balance(r.customer())).isEqualByComparingTo("100000");
		assertThat(refunds.findByOrderId(o.getId()).orElseThrow().getKind()).isEqualTo(OrderRefund.Kind.FULL);
		assertThat(notices(o)).singleElement().satisfies(m -> assertThat(m)
				.contains("Bị từ chối, đã hoàn tiền").contains("Link is invalid").doesNotContain(FakeSmm17.KEY));
	}

	@Test
	void retryableIsRetriedWithBackoffThenRefundedAfterFiveAttempts() throws Exception {
		Ready r = ready("100000");
		String link = link();
		Order o = place(r, link, 1000);
		FAKE.respond("add", new Response(429, "Too Many Requests", 0));

		LocalDateTime before = LocalDateTime.now(java.time.ZoneOffset.UTC);
		submitWorker.runOnce();
		Submission s = submission(o);
		assertThat(s.getState()).isEqualTo(SubmissionState.RETRY_WAIT);
		assertThat(s.getNextAttemptAt()).isAfter(before.plusSeconds(25)); // 30 giây
		assertThat(order(o).getStatus()).isEqualTo(OrderStatus.QUEUED);
		assertThat(notices(o)).isEmpty(); // lỗi tạm: chưa có kết quả cuối → chưa báo

		submitWorker.runOnce(); // chưa tới hạn → không gửi
		assertThat(FAKE.addRequests(link)).hasSize(1);

		for (int i = 2; i <= 5; i++) {
			makeRetryDue(o);
			submitWorker.runOnce();
			assertThat(FAKE.addRequests(link)).hasSize(i);
		}
		assertThat(submission(o).getAttempts()).isEqualTo(5);
		assertThat(order(o).getStatus()).isEqualTo(OrderStatus.REJECTED);
		assertThat(balance(r.customer())).isEqualByComparingTo("100000");
		assertThat(notices(o)).singleElement().satisfies(m -> assertThat(m)
				.contains("Bị từ chối, đã hoàn tiền").contains("Không gửi được sau 5 lần"));

		makeRetryDue(o);
		submitWorker.runOnce();
		assertThat(FAKE.addRequests(link)).hasSize(5);
	}

	@Test
	void backoffSchedule() {
		assertThat(SubmitWorker.backoff(1)).hasSeconds(30);
		assertThat(SubmitWorker.backoff(2)).hasMinutes(1);
		assertThat(SubmitWorker.backoff(3)).hasMinutes(2);
		assertThat(SubmitWorker.backoff(4)).hasMinutes(5);
		assertThat(SubmitWorker.backoff(5)).hasMinutes(10);
		assertThat(SubmitWorker.backoff(9)).hasMinutes(10);
	}

	@Test
	void retryableThenSuccess() throws Exception {
		Ready r = ready("100000");
		Order o = place(r, link(), 1000);
		FAKE.respond("add", new Response(429, "", 0));
		submitWorker.runOnce();
		FAKE.reset();
		makeRetryDue(o);
		submitWorker.runOnce();
		assertThat(order(o).getStatus()).isEqualTo(OrderStatus.PROCESSING);
		assertThat(submission(o).getAttempts()).isEqualTo(2);
	}

	private void assertUnknownNeverResent(Response response) throws Exception {
		Ready r = ready("100000");
		String link = link();
		Order o = place(r, link, 1000);
		FAKE.respond("add", response);
		submitWorker.runOnce();

		assertThat(order(o).getStatus()).isEqualTo(OrderStatus.NEEDS_REVIEW);
		assertThat(submission(o).getState()).isEqualTo(SubmissionState.UNKNOWN);
		assertThat(balance(r.customer())).isEqualByComparingTo("99950.00"); // không tự hoàn
		assertThat(refunds.existsByOrderId(o.getId())).isFalse();
		assertThat(notices(o)).singleElement().satisfies(m -> assertThat(m).contains("KHÔNG RÕ kết quả gửi, cần kiểm tra"));

		FAKE.reset();
		makeRetryDue(o);
		submitWorker.runOnce();
		submitWorker.runOnce();
		assertThat(FAKE.addRequests(link)).isEmpty(); // KHÔNG BAO GIỜ tự gửi lại
		assertThat(order(o).getStatus()).isEqualTo(OrderStatus.NEEDS_REVIEW);
	}

	@Test
	void http500IsUnknown() throws Exception {
		assertUnknownNeverResent(new Response(500, "Internal Server Error", 0));
	}

	@Test
	void undocumented4xxIsUnknown() throws Exception {
		assertUnknownNeverResent(new Response(403, "Forbidden", 0));
	}

	@Test
	void readTimeoutIsUnknown() throws Exception {
		assertUnknownNeverResent(new Response(200, "{\"order\":1}", 4000));
	}

	@Test
	void brokenJsonIsUnknown() throws Exception {
		assertUnknownNeverResent(Response.json("{\"order\": "));
	}

	@Test
	void okWithoutOrderIdIsUnknown() throws Exception {
		assertUnknownNeverResent(Response.json("{\"status\":\"ok\"}"));
	}

	@Test
	void connectionDroppedAfterSendingIsUnknown() throws Exception {
		assertUnknownNeverResent(new Response(FakeSmm17.DROP_CONNECTION, "", 0));
	}

	@Test
	void expiredLeaseBecomesNeedsReviewAndIsNotResent() throws Exception {
		Ready r = ready("100000");
		String link = link();
		Order o = place(r, link, 1000);
		// Mô phỏng worker đã nhận rồi chết giữa chừng.
		jdbc.update("update partner_submissions set state = 'SENDING', attempts = 1, lease_owner = 'w-dead', "
				+ "lease_until = ? where order_id = ?", LocalDateTime.of(2000, 1, 1, 0, 0), o.getId());
		submitWorker.runOnce();
		assertThat(submission(o).getState()).isEqualTo(SubmissionState.UNKNOWN);
		assertThat(order(o).getStatus()).isEqualTo(OrderStatus.NEEDS_REVIEW);
		assertThat(FAKE.addRequests(link)).isEmpty();
		assertThat(notices(o)).singleElement().satisfies(m -> assertThat(m).contains("bị gián đoạn"));
	}

	/** 2 worker chạy song song trên cùng hàng đợi: mỗi đơn chỉ được gửi đúng 1 lần. */
	@Test
	void twoWorkersInParallelNeverDoubleSubmit() throws Exception {
		Ready r = ready("1000000");
		List<String> links = new ArrayList<>();
		List<Order> placed = new ArrayList<>();
		for (int i = 0; i < 12; i++) {
			String l = link();
			links.add(l);
			placed.add(place(r, l, 1000));
		}
		FAKE.reset();
		ExecutorService pool = Executors.newFixedThreadPool(2);
		CountDownLatch go = new CountDownLatch(1);
		List<Future<Integer>> fs = new ArrayList<>();
		for (int t = 0; t < 2; t++) {
			fs.add(pool.submit(() -> {
				go.await();
				int n = 0;
				for (int k = 0; k < 3; k++) {
					n += submitWorker.runOnce();
				}
				return n;
			}));
		}
		go.countDown();
		for (Future<Integer> f : fs) {
			f.get(60, TimeUnit.SECONDS);
		}
		pool.shutdown();

		for (int i = 0; i < links.size(); i++) {
			assertThat(FAKE.addRequests(links.get(i))).as("số lần gửi đơn %d", i).hasSize(1);
			assertThat(order(placed.get(i)).getStatus()).isEqualTo(OrderStatus.PROCESSING);
			assertThat(notices(placed.get(i))).as("số tin đơn mới của đơn %d", i).hasSize(1);
		}
	}
}
