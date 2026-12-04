package com.viplikesub.reseller;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import com.viplikesub.catalog.CustomerCatalogService;
import com.viplikesub.common.ApiException;
import com.viplikesub.common.Money;
import com.viplikesub.order.CommentList;
import com.viplikesub.order.Order;
import com.viplikesub.order.OrderRefund;
import com.viplikesub.order.OrderRefundRepository;
import com.viplikesub.order.OrderRepository;
import com.viplikesub.order.OrderService;
import com.viplikesub.order.OrderStatus;
import com.viplikesub.refill.RefillRequest;
import com.viplikesub.refill.RefillRequestRepository;
import com.viplikesub.refill.RefillService;
import com.viplikesub.user.User;
import com.viplikesub.wallet.WalletService;

/**
 * Các action của API bán lại. Dùng lại đúng luồng đặt đơn / bảo hành của web; không tự gọi mạng, không mở transaction.
 * Không trả trường nào của đối tác: mã dịch vụ = mã gói, mã đơn = mã đơn web, mã bảo hành = mã yêu cầu của web.
 */
@Service
public class ResellerService {

	static final int MAX_IDS = 100;
	/** Mỗi đơn bảo hành là một lần gọi đối tác (tuần tự) nên giới hạn thấp hơn. */
	static final int MAX_REFILLS = 10;
	private static final String CURRENCY = "VND";
	private static final String BAD_ORDER = "Incorrect order ID";
	private static final String BAD_REFILL = "Incorrect refill ID";
	private static final Set<String> REFILL_STATUSES = Set.of("Pending", "Processing", "In progress", "Completed",
			"Rejected", "Canceled", "Error");

	private final CustomerCatalogService catalog;
	private final OrderService orderService;
	private final OrderRepository orders;
	private final OrderRefundRepository refunds;
	private final RefillService refillService;
	private final RefillRequestRepository refills;
	private final WalletService wallet;

	public ResellerService(CustomerCatalogService catalog, OrderService orderService, OrderRepository orders,
			OrderRefundRepository refunds, RefillService refillService, RefillRequestRepository refills,
			WalletService wallet) {
		this.catalog = catalog;
		this.orderService = orderService;
		this.orders = orders;
		this.refunds = refunds;
		this.refillService = refillService;
		this.refills = refills;
		this.wallet = wallet;
	}

	public Object handle(User user, Map<String, String> p) {
		return switch (p.getOrDefault("action", "")) {
			case "services" -> services(user);
			case "add" -> add(user, p);
			case "status" -> status(user, p);
			case "balance" -> Map.of("balance", Money.str(wallet.balance(user.getId())), "currency", CURRENCY);
			case "refill" -> refill(user, p);
			case "refill_status" -> refillStatus(user, p);
			default -> error("Incorrect request");
		};
	}

	static Map<String, Object> error(String message) {
		return Map.of("error", message);
	}

	public record ServiceItem(Long service, String name, String type, String category, String rate, String min,
			String max, boolean refill, boolean cancel) {
	}

	private List<ServiceItem> services(User user) {
		List<ServiceItem> out = new ArrayList<>();
		for (var c : catalog.list(user.getTier())) {
			for (var pr : c.products()) {
				for (var k : pr.packages()) {
					String name = pr.name().equals(k.name()) ? pr.name() : pr.name() + " - " + k.name();
					out.add(new ServiceItem(k.id(), name, k.customComments() ? "Custom Comments" : "Default",
							c.platform() + " - " + c.name(),
							Money.unit(new BigDecimal(k.unitPrice()).multiply(BigDecimal.valueOf(1000))),
							String.valueOf(k.minQty()), String.valueOf(k.maxQty()), k.refill(), false));
				}
			}
		}
		return out;
	}

	private Map<String, Object> add(User user, Map<String, String> p) {
		Long packageId = id(p.get("service"));
		if (packageId == null) {
			return error("Incorrect service ID");
		}
		String q = p.get("quantity");
		Long quantity = q == null || q.isBlank() ? null : id(q);
		String comments = p.get("comments");
		String requestId = p.get("request_id");
		if (requestId == null || requestId.isBlank()) {
			return Map.of("order",
					orderService.place(user.getId(), packageId, p.get("link"), quantity, null, comments).getId());
		}
		if (!requestId.matches("[A-Za-z0-9_-]{1,64}")) {
			return error("Incorrect request_id");
		}
		String hash = ApiKeyService.sha256(requestId);
		Order o = orders.findByUserIdAndApiRequestHash(user.getId(), hash).orElse(null);
		if (o == null) {
			try {
				return Map.of("order", orderService
						.place(user.getId(), packageId, p.get("link"), quantity, null, comments, hash).getId());
			} catch (DataIntegrityViolationException e) {
				// Hai request cùng mã chạy song song: transaction này đã rollback (không trừ tiền), trả đơn của bên thắng.
				o = orders.findByUserIdAndApiRequestHash(user.getId(), hash).orElseThrow(() -> e);
			}
		}
		return sameOrder(o, packageId, p.get("link"), quantity, comments) ? Map.of("order", o.getId())
				: error("request_id already used with different data");
	}

	private static boolean sameOrder(Order o, Long packageId, String link, Long quantity, String comments) {
		if (!o.getPackageId().equals(packageId) || link == null || !o.getLink().equals(link.trim())) {
			return false;
		}
		// Gói Custom Comments: số lượng = số dòng, tham số quantity bị bỏ qua như lúc đặt.
		return o.getComments() == null ? quantity != null && quantity == o.getQuantity()
				: o.getComments().equals(CommentList.join(CommentList.parse(comments)));
	}

	private Object status(User user, Map<String, String> p) {
		if (!p.containsKey("order")) {
			return many(p.get("orders"), BAD_ORDER, MAX_IDS, ids -> {
				Map<String, Object> out = new LinkedHashMap<>();
				ids.forEach(i -> out.put(i, oneStatus(user, i)));
				return out;
			});
		}
		return oneStatus(user, p.get("order"));
	}

	private Map<String, Object> oneStatus(User user, String raw) {
		Long id = id(raw);
		Order o = id == null ? null : orders.findByIdAndUserId(id, user.getId()).orElse(null);
		return o == null ? error(BAD_ORDER) : view(o);
	}

	private Map<String, Object> view(Order o) {
		BigDecimal refunded = refunds.findByOrderId(o.getId()).map(OrderRefund::getAmount).orElse(BigDecimal.ZERO);
		long remains = o.getRemains() != null ? o.getRemains() : o.getStatus() == OrderStatus.COMPLETED ? 0 : o.getQuantity();
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("charge", Money.str(o.getTotal().subtract(refunded)));
		m.put("start_count", String.valueOf(o.getStartCount() == null ? 0 : o.getStartCount()));
		m.put("status", statusName(o.getStatus()));
		m.put("remains", String.valueOf(remains));
		m.put("currency", CURRENCY);
		return m;
	}

	static String statusName(OrderStatus s) {
		return switch (s) {
			case QUEUED -> "Pending";
			case PROCESSING -> "In progress";
			case NEEDS_REVIEW -> "Processing";
			case COMPLETED -> "Completed";
			case PARTIAL -> "Partial";
			case CANCELED, REJECTED -> "Canceled";
		};
	}

	private Object refill(User user, Map<String, String> p) {
		if (!p.containsKey("order")) {
			return many(p.get("orders"), BAD_ORDER, MAX_REFILLS, ids -> ids.stream().map(i -> {
				// Lỗi của một đơn không làm hỏng các đơn còn lại.
				Map<String, Object> r;
				try {
					r = oneRefill(user, i);
				} catch (ApiException e) {
					r = error(message(e));
				}
				return entry("order", i, "refill", r);
			}).toList());
		}
		return oneRefill(user, p.get("order"));
	}

	private Map<String, Object> oneRefill(User user, String raw) {
		Long orderId = id(raw);
		if (orderId == null || orders.findByIdAndUserId(orderId, user.getId()).isEmpty()) {
			return error(BAD_ORDER);
		}
		RefillRequest r = refillService.request(user.getId(), orderId);
		return r.getState() == RefillRequest.State.SUBMITTED ? Map.of("refill", r.getId())
				: error("Refill is not available, try again later");
	}

	private Object refillStatus(User user, Map<String, String> p) {
		if (!p.containsKey("refill")) {
			return many(p.get("refills"), BAD_REFILL, MAX_IDS,
					ids -> ids.stream().map(i -> entry("refill", i, "status", oneRefillStatus(user, i))).toList());
		}
		return oneRefillStatus(user, p.get("refill"));
	}

	private Map<String, Object> oneRefillStatus(User user, String raw) {
		Long id = id(raw);
		RefillRequest r = id == null ? null
				: refills.findById(id).filter(x -> x.getUserId().equals(user.getId())).orElse(null);
		return r == null ? error(BAD_REFILL) : Map.of("status", refillStatusName(r));
	}

	/** Một dòng của phản hồi dạng mảng: {idName: mã, field: giá trị} hoặc {idName: mã, field: {"error": "..."}}. */
	private static Map<String, Object> entry(String idName, String raw, String field, Map<String, Object> result) {
		Long id = id(raw);
		Map<String, Object> m = new LinkedHashMap<>();
		m.put(idName, id == null ? raw : id);
		m.put(field, result.containsKey("error") ? result : result.get(field));
		return m;
	}

	static String refillStatusName(RefillRequest r) {
		return switch (r.getState()) {
			case REQUESTED -> "Pending";
			case REJECTED -> "Rejected";
			case FAILED -> "Error";
			// Chỉ trả trạng thái chuẩn; chữ lạ của đối tác không đi ra ngoài.
			case SUBMITTED -> r.getPartnerStatus() != null && REFILL_STATUSES.contains(r.getPartnerStatus())
					? r.getPartnerStatus() : "Pending";
		};
	}

	private static Object many(String raw, String bad, int max, Function<List<String>, Object> f) {
		List<String> ids = Arrays.stream((raw == null ? "" : raw).split(",")).map(String::trim)
				.filter(s -> !s.isEmpty()).distinct().toList();
		if (ids.isEmpty()) {
			return error(bad);
		}
		if (ids.size() > max) {
			return error("Maximum " + max + " IDs per request");
		}
		return f.apply(ids);
	}

	private static Long id(String s) {
		return s != null && s.trim().matches("[0-9]{1,18}") ? Long.valueOf(s.trim()) : null;
	}

	/** Câu lỗi cho bên gọi: lỗi theo trường lấy câu của trường đầu tiên. */
	static String message(ApiException e) {
		return switch (e.getCode()) {
			case "insufficient_balance" -> "Not enough funds on balance";
			case "maintenance" -> "Service is temporarily unavailable";
			case "refill_unavailable" -> "Refill is not available for this order";
			default -> e.getFields().isEmpty() ? e.getMessage() : switch (e.getFields().keySet().iterator().next()) {
				case "packageId" -> "Incorrect service ID";
				case "link" -> "Incorrect link";
				case "quantity" -> "Incorrect quantity";
				case "comments" -> "Incorrect comments";
				default -> "Incorrect request";
			};
		};
	}
}
