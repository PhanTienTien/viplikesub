package com.viplikesub.refill;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.viplikesub.catalog.ServicePackage;
import com.viplikesub.catalog.ServicePackageRepository;
import com.viplikesub.common.ApiException;
import com.viplikesub.common.Times;
import com.viplikesub.order.Order;
import com.viplikesub.order.OrderRepository;
import com.viplikesub.order.OrderStatus;
import com.viplikesub.order.Submission;
import com.viplikesub.order.SubmissionRepository;
import com.viplikesub.partner.Smm17Client;
import com.viplikesub.partner.Smm17Client.RefillRejected;
import com.viplikesub.partner.Smm17Client.RefillResult;
import com.viplikesub.partner.Smm17Client.RefillSubmitted;

/**
 * Bảo hành (refill). Không bao giờ đụng ví. Lời gọi `refill` chạy NGOÀI transaction; lỗi không khoá đơn.
 * Chờ {@link #COOLDOWN_AFTER_SUBMIT} sau lần đối tác nhận, {@link #COOLDOWN_AFTER_FAILURE} sau lần bị từ chối / lỗi.
 */
@Service
public class RefillService {

	public static final Duration COOLDOWN_AFTER_SUBMIT = Duration.ofHours(24);
	public static final Duration COOLDOWN_AFTER_FAILURE = Duration.ofMinutes(10);

	private final OrderRepository orders;
	private final SubmissionRepository submissions;
	private final ServicePackageRepository packages;
	private final RefillRequestRepository refills;
	private final Smm17Client client;
	private final TransactionTemplate tx;

	public RefillService(OrderRepository orders, SubmissionRepository submissions, ServicePackageRepository packages,
			RefillRequestRepository refills, Smm17Client client, TransactionTemplate tx) {
		this.orders = orders;
		this.submissions = submissions;
		this.packages = packages;
		this.refills = refills;
		this.client = client;
		this.tx = tx;
	}

	/** Đánh giá điều kiện bảo hành. availableAt != null khi chỉ cần chờ tới thời điểm đó. */
	public record Eligibility(boolean supported, boolean available, LocalDateTime availableAt, String reason) {
		static Eligibility no(String reason) {
			return new Eligibility(false, false, null, reason);
		}
	}

	/** Không gọi mạng. `latest` = yêu cầu mới nhất của đơn (có thể null). */
	public static Eligibility evaluate(Order o, ServicePackage pkg, Submission s, RefillRequest latest,
			RefillRequest lastSubmitted, LocalDateTime now) {
		if (pkg == null || !pkg.isRefillEnabled()) {
			return Eligibility.no("Dịch vụ không có bảo hành");
		}
		if (o.getStatus() != OrderStatus.COMPLETED && o.getStatus() != OrderStatus.PARTIAL) {
			return new Eligibility(true, false, null, "Chỉ bảo hành đơn đã hoàn thành");
		}
		if (s == null || s.getPartnerOrderId() == null) {
			return new Eligibility(true, false, null, "Đơn chưa có mã bên cung cấp");
		}
		if (latest != null && latest.getState() == RefillRequest.State.REQUESTED) {
			return new Eligibility(true, false, null, "Đang gửi yêu cầu bảo hành");
		}
		LocalDateTime at = null;
		if (lastSubmitted != null) {
			at = lastSubmitted.getCreatedAt().plus(COOLDOWN_AFTER_SUBMIT);
		}
		if (latest != null && (latest.getState() == RefillRequest.State.REJECTED
				|| latest.getState() == RefillRequest.State.FAILED)) {
			LocalDateTime retryAt = latest.getCreatedAt().plus(COOLDOWN_AFTER_FAILURE);
			at = at == null || retryAt.isAfter(at) ? retryAt : at;
		}
		if (at != null && now.isBefore(at)) {
			return new Eligibility(true, false, at, "Bảo hành được sau " + Times.iso(at));
		}
		return new Eligibility(true, true, null, null);
	}

	public Eligibility eligibility(Order o) {
		ServicePackage pkg = packages.findById(o.getPackageId()).orElse(null);
		Submission s = submissions.findByOrderId(o.getId()).orElse(null);
		return evaluate(o, pkg, s, refills.findTopByOrderIdOrderByIdDesc(o.getId()).orElse(null),
				refills.findTopByOrderIdAndStateOrderByIdDesc(o.getId(), RefillRequest.State.SUBMITTED).orElse(null),
				Times.now());
	}

	private record Claimed(Long refillId, String partnerOrderId) {
	}

	/** Khách yêu cầu bảo hành cho đơn của mình. */
	public RefillRequest request(Long userId, Long orderId) {
		// 1. Transaction ngắn, khoá dòng đơn: hai lần bấm cùng lúc chỉ một lần được ghi nhận.
		Claimed c = tx.execute(st -> {
			Order o = orders.lockById(orderId).filter(x -> x.getUserId().equals(userId))
					.orElseThrow(() -> ApiException.notFound("Không tìm thấy đơn"));
			Eligibility e = eligibility(o);
			if (!e.available()) {
				throw ApiException.badRequest("refill_unavailable", e.reason());
			}
			RefillRequest r = refills.save(new RefillRequest(o.getId(), userId, Times.now()));
			return new Claimed(r.getId(), submissions.findByOrderId(orderId).orElseThrow().getPartnerOrderId());
		});

		// 2. NGOÀI transaction.
		RefillResult result;
		try {
			result = client.refill(c.partnerOrderId());
		} catch (RuntimeException ex) {
			result = new Smm17Client.RefillFailed("Lỗi không mong đợi: " + ex.getClass().getSimpleName());
		}

		// 3. Ghi kết quả.
		RefillResult r = result;
		return tx.execute(st -> {
			RefillRequest req = refills.findById(c.refillId()).orElseThrow();
			LocalDateTime now = Times.now();
			switch (r) {
				case RefillSubmitted ok -> req.submitted(ok.refillId(), now);
				case RefillRejected rej -> req.rejected(rej.message(), now);
				default -> req.failed(r.message(), now);
			}
			return req;
		});
	}

	public List<RefillRequest> history(Long orderId) {
		return refills.findByOrderIdOrderByIdDesc(orderId);
	}
}
