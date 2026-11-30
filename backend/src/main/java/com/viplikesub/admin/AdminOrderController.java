package com.viplikesub.admin;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.viplikesub.auth.AuthUser;
import com.viplikesub.catalog.ServicePackage;
import com.viplikesub.catalog.ServicePackageRepository;
import com.viplikesub.common.Money;
import com.viplikesub.common.PageResponse;
import com.viplikesub.common.Times;
import com.viplikesub.order.Order;
import com.viplikesub.order.OrderRefund;
import com.viplikesub.order.OrderRefundRepository;
import com.viplikesub.order.OrderRepository;
import com.viplikesub.order.OrderStatus;
import com.viplikesub.order.ReviewService;
import com.viplikesub.order.Submission;
import com.viplikesub.order.SubmissionRepository;
import com.viplikesub.order.SubmissionState;
import com.viplikesub.refill.RefillRequest;
import com.viplikesub.refill.RefillRequestRepository;
import com.viplikesub.user.User;
import com.viplikesub.user.UserRepository;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Đơn hàng + đơn đối tác cho admin. Chỉ đọc, trừ 3 thao tác xử lý đơn CẦN KIỂM TRA. Không có API đổi trạng thái tay
 * hay huỷ đơn (smm17 không có API huỷ).
 */
@RestController
@RequestMapping("/api/admin/orders")
public class AdminOrderController {

	private final OrderRepository orders;
	private final SubmissionRepository submissions;
	private final OrderRefundRepository refunds;
	private final UserRepository users;
	private final ServicePackageRepository packages;
	private final ReviewService review;
	private final RefillRequestRepository refills;

	public AdminOrderController(OrderRepository orders, SubmissionRepository submissions,
			OrderRefundRepository refunds, UserRepository users, ServicePackageRepository packages,
			ReviewService review, RefillRequestRepository refills) {
		this.refills = refills;
		this.orders = orders;
		this.submissions = submissions;
		this.refunds = refunds;
		this.users = users;
		this.packages = packages;
		this.review = review;
	}

	public record AdminOrderResponse(Long id, Long userId, String username, String productName, String packageName,
			String partnerServiceId, String link, long quantity, String unitPrice, String total, OrderStatus status,
			String note, String partnerCharge, Long startCount, Long remains, SubmissionState submissionState,
			String partnerOrderId, int attempts, int maxAttempts, String nextAttemptAt, String lastError,
			int syncFailures, String lastSyncedAt, String refunded, String refundKind, String comments,
			String refillState, String refillPartnerStatus, String createdAt, String updatedAt) {
	}

	public record ReasonRequest(
			@NotBlank(message = "Vui lòng nhập lý do") @Size(max = 500, message = "Lý do quá dài") String reason) {
	}

	public record AttachRequest(@NotBlank(message = "Nhập mã đơn trên đối tác") String partnerOrderId,
			@NotBlank(message = "Vui lòng nhập lý do") @Size(max = 500, message = "Lý do quá dài") String reason) {
	}

	@GetMapping
	public PageResponse<AdminOrderResponse> list(@RequestParam(required = false) OrderStatus status,
			@RequestParam(required = false) Long userId, @RequestParam(required = false) String q,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		String like = q == null || q.isBlank() ? null : "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
		String exact = q == null || q.isBlank() ? null : q.trim().replaceFirst("^#", "");
		Page<Order> p = orders.search(status, userId, like, exact,
				PageResponse.request(page, size, Sort.by(Sort.Direction.DESC, "id")));
		List<Long> ids = p.getContent().stream().map(Order::getId).toList();
		Map<Long, Submission> subs = submissions.findByOrderIdIn(ids).stream()
				.collect(Collectors.toMap(Submission::getOrderId, Function.identity()));
		Map<Long, OrderRefund> refs = refunds.findByOrderIdIn(ids).stream()
				.collect(Collectors.toMap(OrderRefund::getOrderId, Function.identity()));
		Map<Long, User> us = users.findAllById(p.getContent().stream().map(Order::getUserId).distinct().toList())
				.stream().collect(Collectors.toMap(User::getId, Function.identity()));
		Map<Long, ServicePackage> pk = packages
				.findAllById(p.getContent().stream().map(Order::getPackageId).distinct().toList()).stream()
				.collect(Collectors.toMap(ServicePackage::getId, Function.identity()));
		Map<Long, RefillRequest> rf = ids.isEmpty() ? Map.of()
				: refills.latestFor(ids).stream().collect(Collectors.toMap(RefillRequest::getOrderId, Function.identity()));
		return PageResponse.of(p, o -> view(o, subs.get(o.getId()), refs.get(o.getId()), us.get(o.getUserId()),
				pk.get(o.getPackageId()), rf.get(o.getId())));
	}

	@GetMapping("/needs-review-count")
	public Map<String, Long> needsReviewCount() {
		return Map.of("count", orders.countByStatus(OrderStatus.NEEDS_REVIEW));
	}

	@PostMapping("/{id}/review/refund")
	public void refund(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
			@Valid @RequestBody ReasonRequest req) {
		review.refund(me.id(), id, req.reason());
	}

	@PostMapping("/{id}/review/retry")
	public void retry(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
			@Valid @RequestBody ReasonRequest req) {
		review.grantOneMoreAttempt(me.id(), id, req.reason());
	}

	@PostMapping("/{id}/review/attach")
	public Map<String, String> attach(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
			@Valid @RequestBody AttachRequest req) {
		return Map.of("partnerStatus", review.attach(me.id(), id, req.partnerOrderId(), req.reason()).status());
	}

	private static AdminOrderResponse view(Order o, Submission s, OrderRefund r, User u, ServicePackage p,
			RefillRequest rf) {
		return new AdminOrderResponse(o.getId(), o.getUserId(), u == null ? null : u.getUsername(), o.getProductName(),
				o.getPackageName(), p == null ? null : p.getPartnerServiceId(), o.getLink(), o.getQuantity(),
				o.getUnitPrice().stripTrailingZeros().toPlainString(), Money.str(o.getTotal()), o.getStatus(),
				o.getNote(), o.getPartnerCharge() == null ? null : o.getPartnerCharge().stripTrailingZeros().toPlainString(),
				o.getStartCount(), o.getRemains(), s == null ? null : s.getState(),
				s == null ? null : s.getPartnerOrderId(), s == null ? 0 : s.getAttempts(),
				s == null ? 0 : s.getMaxAttempts(), s == null ? null : Times.iso(s.getNextAttemptAt()),
				s == null ? null : s.getLastError(), s == null ? 0 : s.getSyncFailures(),
				s == null ? null : Times.iso(s.getLastSyncedAt()), r == null ? null : Money.str(r.getAmount()),
				r == null ? null : r.getKind().name(), o.getComments(), rf == null ? null : rf.getState().name(),
				rf == null ? null : rf.getPartnerStatus(), Times.iso(o.getCreatedAt()), Times.iso(o.getUpdatedAt()));
	}
}
