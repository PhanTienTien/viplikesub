package com.viplikesub.order;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.viplikesub.audit.AuditService;
import com.viplikesub.common.ApiException;
import com.viplikesub.common.Times;
import com.viplikesub.partner.PartnerException;
import com.viplikesub.partner.Smm17Client;
import com.viplikesub.partner.Smm17Client.StatusError;
import com.viplikesub.partner.Smm17Client.StatusOk;
import com.viplikesub.partner.Smm17Client.StatusResult;

/**
 * Admin xử lý đơn CẦN KIỂM TRA sau khi tự xác minh trên đối tác. Mỗi thao tác: bắt buộc lý do, chỉ khi đơn đang
 * NEEDS_REVIEW (kiểm lại dưới khoá), ghi audit. Không có thao tác huỷ hay đổi trạng thái tay.
 */
@Service
public class ReviewService {

	private final OrderRepository orders;
	private final SubmissionRepository submissions;
	private final RefundService refunds;
	private final Smm17Client client;
	private final AuditService audit;
	private final TransactionTemplate tx;

	public ReviewService(OrderRepository orders, SubmissionRepository submissions, RefundService refunds,
			Smm17Client client, AuditService audit, TransactionTemplate tx) {
		this.orders = orders;
		this.submissions = submissions;
		this.refunds = refunds;
		this.client = client;
		this.audit = audit;
		this.tx = tx;
	}

	/** Hoàn toàn bộ tiền đơn. */
	public void refund(Long adminId, Long orderId, String reason) {
		String r = requireReason(reason);
		tx.executeWithoutResult(st -> {
			Order o = lockReviewable(orderId);
			Submission s = submissions.findByOrderId(orderId).orElseThrow();
			if (!refunds.refund(o, OrderRefund.Kind.FULL, o.getTotal(), "Admin hoàn tiền: " + r, adminId)) {
				throw ApiException.conflict("already_refunded", "Đơn đã được hoàn tiền trước đó");
			}
			s.rejected("Admin hoàn tiền: " + r, Times.now());
			o.setStatus(OrderStatus.REJECTED, Times.now());
			audit.record(adminId, "ORDER_REVIEW_REFUND", "order", orderId, r, "amount=" + o.getTotal().toPlainString());
		});
	}

	/** Cấp thêm ĐÚNG 1 lượt gửi (chỉ khi chưa có mã đơn đối tác). */
	public void grantOneMoreAttempt(Long adminId, Long orderId, String reason) {
		String r = requireReason(reason);
		tx.executeWithoutResult(st -> {
			Order o = lockReviewable(orderId);
			Submission s = submissions.findByOrderId(orderId).orElseThrow();
			if (s.getState() != SubmissionState.UNKNOWN || s.getPartnerOrderId() != null) {
				throw ApiException.conflict("not_retryable", "Chỉ cấp lượt gửi cho đơn chưa có mã đơn đối tác");
			}
			s.grantOneMoreAttempt(Times.now());
			o.setStatus(OrderStatus.QUEUED, Times.now());
			audit.record(adminId, "ORDER_REVIEW_RETRY", "order", orderId, r, "attempts=" + s.getAttempts());
		});
	}

	/** Gắn mã đơn có sẵn trên đối tác, sau khi hỏi `status` để xác minh mã tồn tại. */
	public StatusOk attach(Long adminId, Long orderId, String rawPartnerOrderId, String reason) {
		String r = requireReason(reason);
		String pid = rawPartnerOrderId == null ? "" : rawPartnerOrderId.trim();
		if (!pid.matches("[0-9A-Za-z_-]{1,64}")) {
			throw ApiException.field("partnerOrderId", "Mã đơn đối tác không hợp lệ");
		}
		tx.executeWithoutResult(st -> {
			Order o = orders.findById(orderId).orElseThrow(() -> ApiException.notFound("Không tìm thấy đơn"));
			requireReview(o);
			submissions.findByPartnerOrderId(pid).filter(other -> !other.getOrderId().equals(orderId))
					.ifPresent(other -> {
						throw ApiException.field("partnerOrderId", "Mã này đã gắn với đơn #" + other.getOrderId());
					});
		});

		StatusResult result;
		try {
			result = client.status(List.of(pid)).get(pid); // NGOÀI transaction
		} catch (PartnerException e) {
			throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "partner_unavailable",
					"Không kiểm tra được với đối tác: " + e.getMessage());
		}
		if (result instanceof StatusError err) {
			throw ApiException.field("partnerOrderId", "Đối tác không nhận ra mã đơn này: " + err.message());
		}
		StatusOk ok = (StatusOk) result;

		tx.executeWithoutResult(st -> {
			Order o = lockReviewable(orderId);
			Submission s = submissions.findByOrderId(orderId).orElseThrow();
			s.attach(pid, Times.now());
			s.partnerReported(ok.status(), Times.now());
			o.setStatus(OrderStatus.PROCESSING, Times.now());
			o.setProgress(ok.charge(), ok.startCount(), ok.remains(), Times.now());
			audit.record(adminId, "ORDER_REVIEW_ATTACH", "order", orderId, r,
					"partnerOrderId=" + pid + ";partnerStatus=" + ok.status());
		});
		return ok;
	}

	private Order lockReviewable(Long orderId) {
		Order o = orders.lockById(orderId).orElseThrow(() -> ApiException.notFound("Không tìm thấy đơn"));
		requireReview(o);
		return o;
	}

	private static void requireReview(Order o) {
		if (o.getStatus() != OrderStatus.NEEDS_REVIEW) {
			throw ApiException.conflict("not_in_review", "Đơn không ở trạng thái cần kiểm tra (đã có người xử lý?)");
		}
	}

	private static String requireReason(String reason) {
		if (reason == null || reason.isBlank()) {
			throw ApiException.field("reason", "Vui lòng nhập lý do");
		}
		return reason.trim();
	}
}
