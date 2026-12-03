package com.viplikesub.order;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.viplikesub.alert.Alert;
import com.viplikesub.alert.AlertService;
import com.viplikesub.common.Times;
import com.viplikesub.partner.PartnerException;
import com.viplikesub.partner.Smm17Client;
import com.viplikesub.partner.Smm17Client.StatusError;
import com.viplikesub.partner.Smm17Client.StatusOk;
import com.viplikesub.partner.Smm17Client.StatusResult;

import jakarta.persistence.EntityManager;

/**
 * Đồng bộ trạng thái đơn đã gửi, theo lô 100 mã, NGOÀI transaction; mỗi mã một transaction ngắn. Lỗi / trạng thái lạ
 * của cùng một đơn {@value #REVIEW_AFTER} lần liên tiếp → cần kiểm tra.
 */
@Service
public class StatusSyncWorker {

	private static final Logger log = LoggerFactory.getLogger(StatusSyncWorker.class);
	static final int REVIEW_AFTER = 3;
	static final int MAX_BATCHES = 50;

	private final SubmissionRepository submissions;
	private final OrderRepository orders;
	private final Smm17Client client;
	private final RefundService refunds;
	private final AlertService alerts;
	private final TransactionTemplate tx;
	private final EntityManager em;

	public StatusSyncWorker(SubmissionRepository submissions, OrderRepository orders, Smm17Client client,
			RefundService refunds, AlertService alerts, TransactionTemplate tx, EntityManager em) {
		this.submissions = submissions;
		this.orders = orders;
		this.client = client;
		this.refunds = refunds;
		this.alerts = alerts;
		this.tx = tx;
		this.em = em;
	}

	@Scheduled(fixedDelayString = "${orders.sync-interval}", initialDelayString = "${orders.sync-interval}")
	void scheduled() {
		try {
			runOnce();
		} catch (RuntimeException e) {
			log.error("Đồng bộ trạng thái lỗi", e);
		}
	}

	/** Trả số đơn đã xử lý kết quả. */
	public int runOnce() {
		long afterId = 0;
		int handled = 0;
		for (int b = 0; b < MAX_BATCHES; b++) {
			List<Submission> batch = submissions.syncBatch(afterId, PageRequest.of(0, Smm17Client.MAX_STATUS_BATCH));
			if (batch.isEmpty()) {
				break;
			}
			afterId = batch.getLast().getId();
			Map<String, Long> byPartnerId = new LinkedHashMap<>();
			batch.forEach(s -> byPartnerId.put(s.getPartnerOrderId(), s.getId()));

			Map<String, StatusResult> results;
			try {
				results = client.status(List.copyOf(byPartnerId.keySet())); // NGOÀI transaction
			} catch (PartnerException e) {
				// Cả lô lỗi (đối tác sập...): không tính vào từng đơn.
				tx.executeWithoutResult(s -> alerts.raise(Alert.Level.WARN, "order_sync_failed",
						"Không lấy được trạng thái đơn từ đối tác: " + e.getMessage()));
				break;
			}
			for (Map.Entry<String, StatusResult> e : results.entrySet()) {
				Long submissionId = byPartnerId.get(e.getKey());
				tx.executeWithoutResult(s -> apply(submissionId, e.getValue()));
				handled++;
			}
		}
		return handled;
	}

	private void apply(Long submissionId, StatusResult result) {
		LocalDateTime now = Times.now();
		Long orderId = submissions.findById(submissionId).orElseThrow().getOrderId();
		Order o = orders.lockById(orderId).orElseThrow();
		Submission s = submissions.findById(submissionId).orElseThrow();
		em.refresh(s);
		if (s.getState() != SubmissionState.SENT || o.getStatus() != OrderStatus.PROCESSING) {
			return; // đã được xử lý ở nơi khác
		}
		if (result instanceof StatusError err) {
			fail(o, s, "Đối tác báo lỗi trạng thái: " + err.message(), now);
			return;
		}
		StatusOk ok = (StatusOk) result;
		s.partnerReported(ok.status(), now);
		o.setProgress(ok.charge(), ok.startCount(), ok.remains(), now);
		String status = ok.status().trim().toLowerCase(Locale.ROOT);
		switch (status) {
			case "pending", "processing", "in progress" -> s.syncOk(now);
			case "completed" -> {
				s.syncOk(now);
				o.setStatus(OrderStatus.COMPLETED, now);
			}
			case "canceled", "cancelled" -> {
				s.syncOk(now);
				o.setStatus(OrderStatus.CANCELED, now);
				refunds.refund(o, OrderRefund.Kind.FULL, o.getTotal(), "Đối tác huỷ đơn", null);
			}
			case "partial" -> {
				Long remains = ok.remains();
				if (remains == null || remains < 0 || remains > o.getQuantity()) {
					fail(o, s, "Đối tác báo Partial với remains không hợp lệ: " + remains, now);
					return;
				}
				BigDecimal amount = RefundService.partialAmount(o.getTotal(), remains, o.getQuantity());
				s.syncOk(now);
				o.setStatus(OrderStatus.PARTIAL, now);
				refunds.refund(o, OrderRefund.Kind.PARTIAL, amount,
						"Đối tác chạy thiếu " + remains + "/" + o.getQuantity(), null);
			}
			default -> fail(o, s, "Trạng thái lạ từ đối tác: " + ok.status(), now);
		}
	}

	private void fail(Order o, Submission s, String reason, LocalDateTime now) {
		int n = s.syncFailed(reason, now);
		if (n >= REVIEW_AFTER) {
			o.setStatus(OrderStatus.NEEDS_REVIEW, now);
			alerts.raise(Alert.Level.WARN, "order_sync_review",
					"Đơn #" + o.getId() + " lỗi đồng bộ " + n + " lần liên tiếp, cần kiểm tra: " + reason);
		}
	}
}
