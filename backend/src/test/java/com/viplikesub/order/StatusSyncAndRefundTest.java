package com.viplikesub.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import com.viplikesub.FakeSmm17.Response;
import com.viplikesub.OrderIntegrationTest;
import com.viplikesub.common.ApiException;
import com.viplikesub.wallet.TxType;

class StatusSyncAndRefundTest extends OrderIntegrationTest {

	@Autowired
	ReviewService review;

	private Order sentOrder(Ready r, long quantity) {
		Order o = place(r, link(), quantity);
		submitWorker.runOnce();
		assertThat(order(o).getStatus()).isEqualTo(OrderStatus.PROCESSING);
		return o;
	}

	private String pid(Order o) {
		return submission(o).getPartnerOrderId();
	}

	@Test
	void completedAndInProgress() throws Exception {
		Ready r = ready("100000");
		Order o = sentOrder(r, 1000);
		FAKE.status(pid(o), "In progress", 400);
		syncWorker.runOnce();
		assertThat(order(o).getStatus()).isEqualTo(OrderStatus.PROCESSING);
		assertThat(order(o).getRemains()).isEqualTo(400);
		assertThat(order(o).getStartCount()).isEqualTo(100);

		FAKE.status(pid(o), "Completed", 0);
		syncWorker.runOnce();
		assertThat(order(o).getStatus()).isEqualTo(OrderStatus.COMPLETED);
		assertThat(refunds.existsByOrderId(o.getId())).isFalse();
		assertThat(balance(r.customer())).isEqualByComparingTo("99950.00");
	}

	@Test
	void canceledRefundsInFullOnce() throws Exception {
		Ready r = ready("100000");
		Order o = sentOrder(r, 1000);
		FAKE.status(pid(o), "Canceled", 1000);
		syncWorker.runOnce();
		syncWorker.runOnce();
		assertThat(order(o).getStatus()).isEqualTo(OrderStatus.CANCELED);
		assertThat(balance(r.customer())).isEqualByComparingTo("100000");
		assertThat(refunds.countByOrderId(o.getId())).isEqualTo(1);
	}

	@Test
	void partialRefundsMissingShareRoundedDown() throws Exception {
		Ready r = ready("100000");
		packageAdmin.update(adminId(), r.pkg().getId(), new com.viplikesub.catalog.PackageAdminService.PackageUpdate(
				r.pkg().getName(), d("0.0525"), 100, 100000, 0, java.util.Map.of()));
		Order o = sentOrder(r, 333); // 17,49đ
		assertThat(order(o).getTotal()).isEqualByComparingTo("17.49");
		FAKE.status(pid(o), "Partial", 100);
		syncWorker.runOnce();

		// 17,49 × 100 / 333 = 5,2522… → 5,25
		assertThat(RefundService.partialAmount(d("17.49"), 100, 333)).isEqualByComparingTo("5.25");
		assertThat(order(o).getStatus()).isEqualTo(OrderStatus.PARTIAL);
		OrderRefund refund = refunds.findByOrderId(o.getId()).orElseThrow();
		assertThat(refund.getKind()).isEqualTo(OrderRefund.Kind.PARTIAL);
		assertThat(refund.getAmount()).isEqualByComparingTo("5.25");
		assertThat(balance(r.customer())).isEqualByComparingTo("99987.76"); // 100000 − 17,49 + 5,25
	}

	@Test
	void partialAmountBoundaries() {
		assertThat(RefundService.partialAmount(d("50.00"), 0, 1000)).isEqualByComparingTo("0");
		assertThat(RefundService.partialAmount(d("50.00"), 1000, 1000)).isEqualByComparingTo("50.00");
		assertThat(RefundService.partialAmount(d("0.05"), 1, 3)).isEqualByComparingTo("0.01"); // 0,0166 → 0,01
		assertThatThrownBy(() -> RefundService.partialAmount(d("1"), 1001, 1000)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> RefundService.partialAmount(d("1"), -1, 1000)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void partialWithZeroRemainsMarksHandledWithoutWalletCredit() throws Exception {
		Ready r = ready("100000");
		Order o = sentOrder(r, 1000);
		FAKE.status(pid(o), "Partial", 0);
		syncWorker.runOnce();
		assertThat(order(o).getStatus()).isEqualTo(OrderStatus.PARTIAL);
		assertThat(refunds.findByOrderId(o.getId()).orElseThrow().getAmount()).isEqualByComparingTo("0");
		assertThat(balance(r.customer())).isEqualByComparingTo("99950.00");
	}

	@Test
	void strangeStatusThreeTimesNeedsReviewAndNormalStatusResetsCounter() throws Exception {
		Ready r = ready("100000");
		Order o = sentOrder(r, 1000);
		FAKE.status(pid(o), "Weird", 0);
		syncWorker.runOnce();
		syncWorker.runOnce();
		assertThat(submission(o).getSyncFailures()).isEqualTo(2);
		FAKE.status(pid(o), "Processing", 10);
		syncWorker.runOnce();
		assertThat(submission(o).getSyncFailures()).isZero();

		FAKE.statusError(pid(o));
		syncWorker.runOnce();
		FAKE.status(pid(o), "Partial", 5000); // remains > quantity: lạ
		syncWorker.runOnce();
		assertThat(order(o).getStatus()).isEqualTo(OrderStatus.PROCESSING);
		FAKE.status(pid(o), "Weird", 0);
		syncWorker.runOnce();
		assertThat(order(o).getStatus()).isEqualTo(OrderStatus.NEEDS_REVIEW);
		assertThat(refunds.existsByOrderId(o.getId())).isFalse();
	}

	@Test
	void wholeBatchFailureDoesNotPushOrdersToReview() throws Exception {
		Ready r = ready("100000");
		Order o = sentOrder(r, 1000);
		FAKE.respond("status", new Response(500, "down", 0));
		for (int i = 0; i < 4; i++) {
			syncWorker.runOnce();
		}
		assertThat(order(o).getStatus()).isEqualTo(OrderStatus.PROCESSING);
		assertThat(submission(o).getSyncFailures()).isZero();
	}

	@Test
	void statusRequestUsesOrdersBatchParameter() throws Exception {
		Ready r = ready("100000");
		Order a = sentOrder(r, 1000);
		Order b = sentOrder(r, 1000);
		FAKE.status(pid(a), "Processing", 1);
		FAKE.status(pid(b), "Processing", 1);
		FAKE.reset();
		FAKE.status(pid(a), "Processing", 1);
		FAKE.status(pid(b), "Processing", 1);
		syncWorker.runOnce();
		var statusReqs = FAKE.requests().stream().filter(q -> "status".equals(q.get("action"))).toList();
		assertThat(statusReqs).isNotEmpty();
		assertThat(statusReqs.getFirst().get("orders")).contains(pid(a)).contains(pid(b)).contains(",");
	}

	// ---- Hoàn tiền đúng 1 lần khi nhiều nơi cùng hoàn ----

	private <T> List<Object> race(List<Callable<T>> tasks) throws Exception {
		ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
		CountDownLatch go = new CountDownLatch(1);
		List<Future<Object>> fs = new ArrayList<>();
		for (Callable<T> t : tasks) {
			fs.add(pool.submit(() -> {
				go.await();
				try {
					return t.call();
				} catch (Exception e) {
					return e;
				}
			}));
		}
		go.countDown();
		List<Object> out = new ArrayList<>();
		for (Future<Object> f : fs) {
			out.add(f.get(60, TimeUnit.SECONDS));
		}
		pool.shutdown();
		return out;
	}

	private Order needsReview(Ready r) {
		Order o = place(r, link(), 1000);
		FAKE.respond("add", new Response(500, "x", 0));
		submitWorker.runOnce();
		FAKE.reset();
		assertThat(order(o).getStatus()).isEqualTo(OrderStatus.NEEDS_REVIEW);
		return o;
	}

	@Test
	void twoAdminsRefundingAtOnceRefundExactlyOnce() throws Exception {
		Ready r = ready("100000");
		Order o = needsReview(r);
		Long admin = adminId();
		List<Object> results = race(List.of(() -> {
			review.refund(admin, o.getId(), "admin 1");
			return "ok";
		}, () -> {
			review.refund(admin, o.getId(), "admin 2");
			return "ok";
		}, () -> {
			review.refund(admin, o.getId(), "admin 3");
			return "ok";
		}));
		assertThat(results.stream().filter("ok"::equals)).hasSize(1);
		assertThat(results.stream().filter(x -> x instanceof ApiException e && e.getStatus() == HttpStatus.CONFLICT))
				.hasSize(2);
		assertThat(refunds.countByOrderId(o.getId())).isEqualTo(1);
		assertThat(ledger.findAll().stream()
				.filter(t -> o.getId().equals(t.getOrderId()) && t.getType() == TxType.REFUND)).hasSize(1);
		assertThat(balance(r.customer())).isEqualByComparingTo("100000");
	}

	@Test
	void syncCanceledAndAdminRefundAtOnceRefundExactlyOnce() throws Exception {
		Ready r = ready("100000");
		Order o = sentOrder(r, 1000);
		// Đồng bộ lỗi 3 lần → cần kiểm tra, nhưng đối tác sau đó báo Canceled.
		FAKE.statusError(pid(o));
		syncWorker.runOnce();
		syncWorker.runOnce();
		syncWorker.runOnce();
		assertThat(order(o).getStatus()).isEqualTo(OrderStatus.NEEDS_REVIEW);
		Long admin = adminId();
		review.attach(admin, o.getId(), pidOrThrow(o), "đối tác đã chạy lại");
		FAKE.status(pid(o), "Canceled", 1000);

		List<Object> results = race(List.of(() -> syncWorker.runOnce(), () -> {
			review.refund(admin, o.getId(), "hoàn tay");
			return "ok";
		}));
		assertThat(refunds.countByOrderId(o.getId())).isEqualTo(1);
		assertThat(balance(r.customer())).isEqualByComparingTo("100000");
		assertThat(results).hasSize(2);
	}

	/** Hai transaction cùng hoàn một đơn (khoá dòng đơn tuần tự hoá): chỉ một lần được cộng tiền. */
	@Test
	void concurrentRefundServiceCallsRefundOnce() throws Exception {
		Ready r = ready("100000");
		Order o = place(r, link(), 1000);
		var tx = context.getBean(org.springframework.transaction.support.TransactionTemplate.class);
		var refundService = context.getBean(RefundService.class);
		List<Callable<Boolean>> tasks = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			tasks.add(() -> tx.execute(s -> refundService.refund(orders.lockById(o.getId()).orElseThrow(),
					OrderRefund.Kind.FULL, o.getTotal(), "race", null)));
		}
		List<Object> results = race(tasks);
		assertThat(results.stream().filter(Boolean.TRUE::equals)).hasSize(1);
		assertThat(results.stream().filter(Boolean.FALSE::equals)).hasSize(3);
		assertThat(refunds.countByOrderId(o.getId())).isEqualTo(1);
		assertThat(balance(r.customer())).isEqualByComparingTo("100000");
	}

	@Test
	void refundOutsideTransactionIsRefused() throws Exception {
		Ready r = ready("100000");
		Order o = place(r, link(), 1000);
		var refundService = context.getBean(RefundService.class);
		assertThatThrownBy(() -> refundService.refund(o, OrderRefund.Kind.FULL, o.getTotal(), "x", null))
				.isInstanceOf(org.springframework.transaction.IllegalTransactionStateException.class);
	}

	private String pidOrThrow(Order o) {
		String p = pid(o);
		assertThat(p).isNotNull();
		FAKE.status(p, "Processing", 1000);
		return p;
	}
}
