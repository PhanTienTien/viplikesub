package com.viplikesub.order;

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
import com.viplikesub.catalog.CustomerCatalogService;
import com.viplikesub.common.Money;
import com.viplikesub.common.PageResponse;
import com.viplikesub.common.Times;
import com.viplikesub.user.UserRepository;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** API cho khách. Không lộ tên / mã / giá vốn đối tác. Không có API huỷ đơn. */
@RestController
public class OrderController {

	private static final Sort NEWEST = Sort.by(Sort.Direction.DESC, "id");

	private final OrderService orders;
	private final CustomerCatalogService catalog;
	private final OrderRefundRepository refunds;
	private final UserRepository users;

	public OrderController(OrderService orders, CustomerCatalogService catalog, OrderRefundRepository refunds,
			UserRepository users) {
		this.orders = orders;
		this.catalog = catalog;
		this.refunds = refunds;
		this.users = users;
	}

	public record QuoteRequest(@NotNull(message = "Chọn gói dịch vụ") Long packageId,
			@NotNull(message = "Vui lòng nhập số lượng") Long quantity) {
	}

	public record PlaceRequest(@NotNull(message = "Chọn gói dịch vụ") Long packageId,
			@NotNull(message = "Vui lòng nhập link") @Size(max = 500, message = "Link quá dài") String link,
			@NotNull(message = "Vui lòng nhập số lượng") Long quantity,
			@Size(max = 500, message = "Ghi chú tối đa 500 ký tự") String note) {
	}

	public record QuoteResponse(Long packageId, String unitPrice, long quantity, String total) {
	}

	public record OrderResponse(Long id, String productName, String packageName, String link, long quantity,
			String unitPrice, String total, OrderStatus status, String refunded, Long startCount, Long remains,
			String note, String createdAt, String updatedAt) {
	}

	@GetMapping("/api/services")
	public List<CustomerCatalogService.CategoryItem> services(@AuthenticationPrincipal AuthUser me) {
		return catalog.list(users.findById(me.id()).orElseThrow().getTier());
	}

	@PostMapping("/api/orders/quote")
	public QuoteResponse quote(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody QuoteRequest req) {
		OrderService.Quote q = orders.quote(me.id(), req.packageId(), req.quantity());
		return new QuoteResponse(q.pkg().getId(), plain(q.unitPrice()), req.quantity(), Money.str(q.total()));
	}

	@PostMapping("/api/orders")
	@ResponseStatus(HttpStatus.CREATED)
	public OrderResponse place(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody PlaceRequest req) {
		Order o = orders.place(me.id(), req.packageId(), req.link(), req.quantity(), req.note());
		return view(o, Map.of());
	}

	@GetMapping("/api/orders")
	public PageResponse<OrderResponse> mine(@AuthenticationPrincipal AuthUser me,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		Page<Order> p = orders.mine(me.id(), PageResponse.request(page, size, NEWEST));
		Map<Long, OrderRefund> r = refunds.findByOrderIdIn(p.getContent().stream().map(Order::getId).toList()).stream()
				.collect(Collectors.toMap(OrderRefund::getOrderId, Function.identity()));
		return PageResponse.of(p, o -> view(o, r));
	}

	@GetMapping("/api/orders/{id}")
	public OrderResponse one(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
		Order o = orders.mineOne(me.id(), id);
		return view(o, refunds.findByOrderId(id).map(x -> Map.of(id, x)).orElse(Map.of()));
	}

	private static OrderResponse view(Order o, Map<Long, OrderRefund> refunds) {
		OrderRefund r = refunds.get(o.getId());
		return new OrderResponse(o.getId(), o.getProductName(), o.getPackageName(), o.getLink(), o.getQuantity(),
				plain(o.getUnitPrice()), Money.str(o.getTotal()), o.getStatus(), r == null ? null : Money.str(r.getAmount()),
				o.getStartCount(), o.getRemains(), o.getNote(), Times.iso(o.getCreatedAt()), Times.iso(o.getUpdatedAt()));
	}

	private static String plain(java.math.BigDecimal v) {
		return Money.unit(v);
	}
}
