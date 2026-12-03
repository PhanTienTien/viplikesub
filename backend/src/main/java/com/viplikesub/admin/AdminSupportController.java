package com.viplikesub.admin;

import java.util.List;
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
import com.viplikesub.common.PageResponse;
import com.viplikesub.common.Times;
import com.viplikesub.order.Order;
import com.viplikesub.order.OrderRepository;
import com.viplikesub.order.OrderStatus;
import com.viplikesub.order.Submission;
import com.viplikesub.order.SubmissionRepository;
import com.viplikesub.order.SubmissionState;
import com.viplikesub.support.SupportRequest;
import com.viplikesub.support.SupportRequestRepository;
import com.viplikesub.support.SupportService;
import com.viplikesub.user.User;
import com.viplikesub.user.UserRepository;

/** Yêu cầu hỗ trợ của mọi khách, kèm trạng thái phía smm17 (lấy từ lần đồng bộ gần nhất, không gọi mạng). */
@RestController
@RequestMapping("/api/admin/support")
public class AdminSupportController {

	private final SupportService support;
	private final SupportRequestRepository requests;
	private final OrderRepository orders;
	private final SubmissionRepository submissions;
	private final ServicePackageRepository packages;
	private final UserRepository users;

	public AdminSupportController(SupportService support, SupportRequestRepository requests, OrderRepository orders,
			SubmissionRepository submissions, ServicePackageRepository packages, UserRepository users) {
		this.support = support;
		this.requests = requests;
		this.orders = orders;
		this.submissions = submissions;
		this.packages = packages;
		this.users = users;
	}

	public record SupportRow(Long id, Long orderId, Long packageId, String username, String productName, String link,
			OrderStatus orderStatus, SupportRequest.State state, String message, String reply, String createdAt,
			String resolvedAt, String partnerServiceId, String partnerOrderId, String partnerStatus,
			String partnerStatusAt, String lastSyncedAt, SubmissionState submissionState, String lastError) {
	}

	public record ResolveRequest(String reply) {
	}

	@GetMapping
	public PageResponse<SupportRow> list(@RequestParam(required = false) SupportRequest.State state,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		Page<SupportRequest> p = requests.search(state,
				PageResponse.request(page, size, Sort.by(Sort.Direction.DESC, "id")));
		List<Long> ids = p.getContent().stream().map(SupportRequest::getOrderId).distinct().toList();
		Map<Long, Order> os = orders.findAllById(ids).stream()
				.collect(Collectors.toMap(Order::getId, Function.identity()));
		Map<Long, Submission> subs = submissions.findByOrderIdIn(ids).stream()
				.collect(Collectors.toMap(Submission::getOrderId, Function.identity()));
		Map<Long, ServicePackage> pk = packages
				.findAllById(os.values().stream().map(Order::getPackageId).distinct().toList()).stream()
				.collect(Collectors.toMap(ServicePackage::getId, Function.identity()));
		Map<Long, String> names = users
				.findAllById(p.getContent().stream().map(SupportRequest::getUserId).distinct().toList()).stream()
				.collect(Collectors.toMap(User::getId, User::getUsername));
		return PageResponse.of(p, r -> {
			Order o = os.get(r.getOrderId());
			Submission s = subs.get(r.getOrderId());
			ServicePackage k = pk.get(o.getPackageId());
			return new SupportRow(r.getId(), o.getId(), o.getPackageId(), names.get(r.getUserId()), o.getProductName(),
					o.getLink(), o.getStatus(), r.getState(), r.getMessage(), r.getReply(), Times.iso(r.getCreatedAt()),
					Times.iso(r.getResolvedAt()), k == null ? null : k.getPartnerServiceId(),
					s == null ? null : s.getPartnerOrderId(), s == null ? null : s.getPartnerStatus(),
					s == null ? null : Times.iso(s.getPartnerStatusAt()),
					s == null ? null : Times.iso(s.getLastSyncedAt()), s == null ? null : s.getState(),
					s == null ? null : s.getLastError());
		});
	}

	@PostMapping("/{id}/resolve")
	public void resolve(@AuthenticationPrincipal AuthUser me, @PathVariable Long id, @RequestBody ResolveRequest req) {
		support.resolve(me.id(), id, req.reply());
	}
}
