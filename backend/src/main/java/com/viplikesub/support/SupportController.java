package com.viplikesub.support;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.viplikesub.auth.AuthUser;
import com.viplikesub.common.Money;
import com.viplikesub.common.PageResponse;
import com.viplikesub.common.Times;
import com.viplikesub.order.Order;
import com.viplikesub.order.OrderRefund;
import com.viplikesub.order.OrderRefundRepository;
import com.viplikesub.order.OrderRepository;
import com.viplikesub.order.OrderStatus;

/** Trang Hỗ trợ của khách: đơn chưa thành công của chính khách. Không có trường nào của đối tác. */
@RestController
public class SupportController {

	private final SupportService support;
	private final SupportRequestRepository requests;
	private final OrderRepository orders;
	private final OrderRefundRepository refunds;

	public SupportController(SupportService support, SupportRequestRepository requests, OrderRepository orders,
			OrderRefundRepository refunds) {
		this.support = support;
		this.requests = requests;
		this.orders = orders;
		this.refunds = refunds;
	}

	public record CreateRequest(String message) {
	}

	public record RequestView(SupportRequest.State state, String message, String reply, String createdAt,
			String resolvedAt) {
		static RequestView of(SupportRequest r) {
			return r == null ? null
					: new RequestView(r.getState(), r.getMessage(), r.getReply(), Times.iso(r.getCreatedAt()),
							Times.iso(r.getResolvedAt()));
		}
	}

	/** {@code packageId} = mã dịch vụ trên web (không phải mã của đối tác). */
	public record SupportOrder(Long packageId, Long orderId, String productName, OrderStatus status, String refunded,
			RequestView request, String createdAt) {
	}

	@GetMapping("/api/support/orders")
	public PageResponse<SupportOrder> list(@AuthenticationPrincipal AuthUser me,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		Page<Order> p = orders.findByUserIdAndStatusNot(me.id(), OrderStatus.COMPLETED,
				PageResponse.request(page, size, Sort.by(Sort.Direction.DESC, "id")));
		List<Long> ids = p.getContent().stream().map(Order::getId).toList();
		Map<Long, SupportRequest> latest = ids.isEmpty() ? Map.of()
				: requests.latestFor(ids).stream()
						.collect(Collectors.toMap(SupportRequest::getOrderId, Function.identity()));
		Map<Long, OrderRefund> refs = refunds.findByOrderIdIn(ids).stream()
				.collect(Collectors.toMap(OrderRefund::getOrderId, Function.identity()));
		return PageResponse.of(p, o -> {
			OrderRefund r = refs.get(o.getId());
			return new SupportOrder(o.getPackageId(), o.getId(), o.getProductName(), o.getStatus(),
					r == null ? null : Money.str(r.getAmount()), RequestView.of(latest.get(o.getId())),
					Times.iso(o.getCreatedAt()));
		});
	}

	@PostMapping("/api/support/orders/{orderId}")
	@ResponseStatus(HttpStatus.CREATED)
	public RequestView create(@AuthenticationPrincipal AuthUser me, @PathVariable Long orderId,
			@RequestBody CreateRequest req) {
		return RequestView.of(support.create(me.id(), orderId, req.message()));
	}
}
