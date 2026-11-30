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
import com.viplikesub.refill.RefillRequest;
import com.viplikesub.refill.RefillRequestRepository;
import com.viplikesub.refill.RefillService;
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
	private final RefillService refillService;
	private final RefillRequestRepository refillRequests;

	public OrderController(OrderService orders, CustomerCatalogService catalog, OrderRefundRepository refunds,
			UserRepository users, RefillService refillService, RefillRequestRepository refillRequests) {
		this.orders = orders;
		this.catalog = catalog;
		this.refunds = refunds;
		this.users = users;
		this.refillService = refillService;
		this.refillRequests = refillRequests;
	}

	public record QuoteRequest(@NotNull(message = "Chọn gói dịch vụ") Long packageId, Long quantity,
			@Size(max = 200_000, message = "Danh sách bình luận quá dài") String comments) {
	}

	public record PlaceRequest(@NotNull(message = "Chọn gói dịch vụ") Long packageId,
			@NotNull(message = "Vui lòng nhập link") @Size(max = 500, message = "Link quá dài") String link,
			Long quantity, @Size(max = 500, message = "Ghi chú tối đa 500 ký tự") String note,
			@Size(max = 200_000, message = "Danh sách bình luận quá dài") String comments) {
	}

	public record QuoteResponse(Long packageId, String unitPrice, long quantity, String total) {
	}

	public record RefillView(RefillRequest.State state, String partnerStatus, String error, String createdAt) {
	}

	public record OrderResponse(Long id, String productName, String packageName, String link, long quantity,
			String unitPrice, String total, OrderStatus status, String refunded, Long startCount, Long remains,
			String note, String comments, boolean refillSupported, boolean refillAvailable, String refillAvailableAt,
			RefillView lastRefill, String createdAt, String updatedAt) {
	}

	@GetMapping("/api/services")
	public List<CustomerCatalogService.CategoryItem> services(@AuthenticationPrincipal AuthUser me) {
		return catalog.list(users.findById(me.id()).orElseThrow().getTier());
	}

	@PostMapping("/api/orders/quote")
	public QuoteResponse quote(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody QuoteRequest req) {
		OrderService.Quote q = orders.quote(me.id(), req.packageId(), req.quantity(), req.comments());
		return new QuoteResponse(q.pkg().getId(), plain(q.unitPrice()), q.quantity(), Money.str(q.total()));
	}

	@PostMapping("/api/orders")
	@ResponseStatus(HttpStatus.CREATED)
	public OrderResponse place(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody PlaceRequest req) {
		Order o = orders.place(me.id(), req.packageId(), req.link(), req.quantity(), req.note(), req.comments());
		return view(o, Map.of(), Map.of());
	}

	/** Khách yêu cầu bảo hành. Không đụng ví. */
	@PostMapping("/api/orders/{id}/refill")
	public OrderResponse refill(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
		refillService.request(me.id(), id);
		return one(me, id);
	}

	@GetMapping("/api/orders")
	public PageResponse<OrderResponse> mine(@AuthenticationPrincipal AuthUser me,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		Page<Order> p = orders.mine(me.id(), PageResponse.request(page, size, NEWEST));
		List<Long> ids = p.getContent().stream().map(Order::getId).toList();
		Map<Long, OrderRefund> r = refunds.findByOrderIdIn(ids).stream()
				.collect(Collectors.toMap(OrderRefund::getOrderId, Function.identity()));
		Map<Long, RefillRequest> rf = ids.isEmpty() ? Map.of()
				: refillRequests.latestFor(ids).stream()
						.collect(Collectors.toMap(RefillRequest::getOrderId, Function.identity()));
		return PageResponse.of(p, o -> view(o, r, rf));
	}

	@GetMapping("/api/orders/{id}")
	public OrderResponse one(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
		Order o = orders.mineOne(me.id(), id);
		return view(o, refunds.findByOrderId(id).map(x -> Map.of(id, x)).orElse(Map.of()),
				refillRequests.findTopByOrderIdOrderByIdDesc(id).map(x -> Map.of(id, x)).orElse(Map.of()));
	}

	private OrderResponse view(Order o, Map<Long, OrderRefund> refunds, Map<Long, RefillRequest> lastRefills) {
		OrderRefund r = refunds.get(o.getId());
		RefillService.Eligibility e = refillService.eligibility(o);
		RefillRequest last = lastRefills.get(o.getId());
		RefillView lastView = last == null ? null
				: new RefillView(last.getState(), last.getPartnerStatus(), customerError(last.getError()),
						Times.iso(last.getCreatedAt()));
		return new OrderResponse(o.getId(), o.getProductName(), o.getPackageName(), o.getLink(), o.getQuantity(),
				plain(o.getUnitPrice()), Money.str(o.getTotal()), o.getStatus(), r == null ? null : Money.str(r.getAmount()),
				o.getStartCount(), o.getRemains(), o.getNote(), o.getComments(), e.supported(), e.available(),
				Times.iso(e.availableAt()), lastView, Times.iso(o.getCreatedAt()), Times.iso(o.getUpdatedAt()));
	}

	/** Lý do từ chối cho khách: bỏ chữ "Đối tác" để không lộ bên cung cấp (thông điệp đã che key). */
	static String customerError(String error) {
		if (error == null) {
			return null;
		}
		return error.replaceFirst("^Đối tác báo lỗi: ", "Bị từ chối: ").replaceAll("(?i)đối tác", "bên cung cấp");
	}

	private static String plain(java.math.BigDecimal v) {
		return Money.unit(v);
	}
}
