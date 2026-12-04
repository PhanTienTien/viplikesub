package com.viplikesub.partner;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.ConnectException;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Client SMM API v2 của smm17. KHÔNG BAO GIỜ được gọi bên trong transaction (đặc biệt transaction có đụng ví).
 * Mọi thông điệp lỗi đã được che key.
 */
@Component
public class Smm17Client {

	private final PartnerProperties props;
	private final ObjectMapper mapper;
	private final HttpClient http;

	public Smm17Client(PartnerProperties props, ObjectMapper mapper) {
		this.props = props;
		this.mapper = mapper;
		this.http = HttpClient.newBuilder()
				.connectTimeout(props.connectTimeout())
				.followRedirects(HttpClient.Redirect.NEVER)
				.version(HttpClient.Version.HTTP_1_1)
				.build();
	}

	public record ServiceItem(String serviceId, String name, String type, String category, BigDecimal rate, long min,
			long max, boolean refill) {
	}

	public record Balance(BigDecimal balance, String currency) {
	}

	/** Danh mục dịch vụ. Lỗi, sai dạng hoặc rỗng → ném {@link PartnerException} để nơi gọi không thay đổi gì. */
	public List<ServiceItem> services() {
		JsonNode root = call("services", Map.of());
		if (!root.isArray()) {
			throw new PartnerException(PartnerException.Kind.BAD_RESPONSE, "Danh mục không phải mảng JSON");
		}
		if (root.isEmpty()) {
			throw new PartnerException(PartnerException.Kind.EMPTY, "Danh mục rỗng");
		}
		List<ServiceItem> items = new ArrayList<>(root.size());
		for (JsonNode n : root) {
			ServiceItem item = parseService(n);
			if (item != null) {
				items.add(item);
			}
		}
		if (items.isEmpty()) {
			throw new PartnerException(PartnerException.Kind.BAD_RESPONSE, "Không đọc được dịch vụ nào trong danh mục");
		}
		return items;
	}

	public Balance balance() {
		JsonNode root = call("balance", Map.of());
		BigDecimal value = root.isObject() ? LenientJson.decimal(root, "balance") : null;
		if (value == null) {
			throw new PartnerException(PartnerException.Kind.BAD_RESPONSE, "Phản hồi số dư không hợp lệ");
		}
		String currency = LenientJson.text(root, "currency");
		return new Balance(value, currency == null ? "" : currency);
	}

	/** Kết quả gửi đơn, đã phân loại theo quy tắc chống tạo đơn trùng. */
	public sealed interface SubmitResult permits Sent, Rejected, Retryable, Unknown {
		String message();
	}

	/** Đối tác đã nhận đơn và trả mã. */
	public record Sent(String partnerOrderId, String message) implements SubmitResult {
	}

	/** Đối tác từ chối rõ ràng ({"error"}): chắc chắn không có đơn. */
	public record Rejected(String message) implements SubmitResult {
	}

	/** Chắc chắn request chưa tới đối tác (không kết nối được, 429, đang tắt): gửi lại được. */
	public record Retryable(String message) implements SubmitResult {
	}

	/** Không biết đối tác đã tạo đơn hay chưa: KHÔNG BAO GIỜ tự gửi lại. */
	public record Unknown(String message) implements SubmitResult {
	}

	/**
	 * Gửi đơn. Chỉ gửi đúng key, action, service, link, quantity. Không ném lỗi cho kết quả dự kiến được; mọi thông điệp
	 * đã che key.
	 */
	public SubmitResult add(String serviceId, String link, long quantity) {
		return add(serviceId, link, quantity, null);
	}

	/**
	 * Gửi đơn; {@code comments} chỉ dành cho dịch vụ Custom Comments (mỗi phần tử 1 bình luận, nối bằng xuống dòng).
	 * null → không gửi tham số comments.
	 */
	public SubmitResult add(String serviceId, String link, long quantity, List<String> comments) {
		Map<String, String> params = new LinkedHashMap<>();
		params.put("service", serviceId);
		params.put("link", link);
		params.put("quantity", String.valueOf(quantity));
		if (comments != null) {
			params.put("comments", String.join("\n", comments));
		}
		JsonNode root;
		try {
			root = call("add", params);
		} catch (PartnerException e) {
			return switch (e.getKind()) {
				case PARTNER_ERROR -> new Rejected(e.getMessage());
				case DISABLED, CONNECT -> new Retryable(e.getMessage());
				case HTTP_STATUS -> e.getHttpStatus() == 429 ? new Retryable(e.getMessage()) : new Unknown(e.getMessage());
				case READ_TIMEOUT, IO_UNCERTAIN, BAD_RESPONSE, EMPTY -> new Unknown(e.getMessage());
			};
		}
		String id = root.isObject() ? LenientJson.text(root, "order") : null;
		if (id == null || id.isBlank()) {
			return new Unknown("Phản hồi đối tác không có mã đơn");
		}
		return new Sent(id, "Đối tác nhận đơn " + id);
	}

	/** Trạng thái một đơn đối tác. */
	public sealed interface StatusResult permits StatusOk, StatusError {
	}

	public record StatusOk(String status, BigDecimal charge, Long startCount, Long remains) implements StatusResult {
	}

	public record StatusError(String message) implements StatusResult {
	}

	public static final int MAX_STATUS_BATCH = 100;

	/**
	 * Hỏi trạng thái tối đa 100 mã bằng `orders=`. Cả lô lỗi → ném {@link PartnerException}; từng mã lỗi / thiếu →
	 * {@link StatusError}.
	 */
	public Map<String, StatusResult> status(List<String> partnerOrderIds) {
		if (partnerOrderIds.isEmpty() || partnerOrderIds.size() > MAX_STATUS_BATCH) {
			throw new IllegalArgumentException("Cần 1–" + MAX_STATUS_BATCH + " mã đơn");
		}
		JsonNode root = call("status", Map.of("orders", String.join(",", partnerOrderIds)));
		if (!root.isObject()) {
			throw new PartnerException(PartnerException.Kind.BAD_RESPONSE, "Phản hồi trạng thái không phải object");
		}
		Map<String, StatusResult> out = new LinkedHashMap<>();
		for (String id : partnerOrderIds) {
			JsonNode n = root.get(id);
			if (n == null || !n.isObject()) {
				out.put(id, new StatusError("Đối tác không trả trạng thái cho mã này"));
			} else if (n.has("error")) {
				out.put(id, new StatusError(mask(LenientJson.text(n, "error"))));
			} else {
				String st = LenientJson.text(n, "status");
				out.put(id, st == null ? new StatusError("Thiếu trạng thái")
						: new StatusOk(mask(st), LenientJson.decimal(n, "charge"), LenientJson.whole(n, "start_count"),
								LenientJson.whole(n, "remains")));
			}
		}
		return out;
	}

	/** Kết quả gửi bảo hành. Bảo hành không đụng tiền nên lỗi nào cũng chỉ là "thất bại, thử lại sau". */
	public sealed interface RefillResult permits RefillSubmitted, RefillRejected, RefillFailed {
		String message();
	}

	public record RefillSubmitted(String refillId, String message) implements RefillResult {
	}

	public record RefillRejected(String message) implements RefillResult {
	}

	public record RefillFailed(String message) implements RefillResult {
	}

	public RefillResult refill(String partnerOrderId) {
		JsonNode root;
		try {
			root = call("refill", Map.of("order", partnerOrderId));
		} catch (PartnerException e) {
			return e.getKind() == PartnerException.Kind.PARTNER_ERROR ? new RefillRejected(e.getMessage())
					: new RefillFailed(e.getMessage());
		}
		String id = root.isObject() ? LenientJson.text(root, "refill") : null;
		if (id == null || id.isBlank()) {
			return new RefillFailed("Phản hồi đối tác không có mã bảo hành");
		}
		return new RefillSubmitted(id, "Đối tác nhận bảo hành " + id);
	}

	/** Trạng thái bảo hành theo lô (`refills=`). Mỗi mã: chuỗi trạng thái, hoặc null nếu đối tác báo lỗi / thiếu. */
	public Map<String, String> refillStatus(List<String> refillIds) {
		if (refillIds.isEmpty() || refillIds.size() > MAX_STATUS_BATCH) {
			throw new IllegalArgumentException("Cần 1–" + MAX_STATUS_BATCH + " mã bảo hành");
		}
		JsonNode root = call("refill_status", Map.of("refills", String.join(",", refillIds)));
		if (!root.isObject() && !root.isArray()) {
			throw new PartnerException(PartnerException.Kind.BAD_RESPONSE, "Phản hồi trạng thái bảo hành không hợp lệ");
		}
		Map<String, String> out = new LinkedHashMap<>();
		for (String id : refillIds) {
			JsonNode n = root.isObject() ? root.get(id) : refillEntry(root, id);
			String st = null;
			if (n != null && n.isObject() && !n.has("error")) {
				st = LenientJson.text(n, "status");
			} else if (n != null && n.isString()) {
				st = n.asString().trim();
			}
			out.put(id, st == null || st.isBlank() ? null : mask(st.length() > 100 ? st.substring(0, 100) : st));
		}
		return out;
	}

	/** Dạng mảng theo tài liệu smm17: [{"refill":1,"status":"Completed"},{"refill":3,"status":{"error":"..."}}]. */
	private static JsonNode refillEntry(JsonNode array, String id) {
		for (JsonNode n : array) {
			if (n.isObject() && id.equals(LenientJson.text(n, "refill"))) {
				return n;
			}
		}
		return null;
	}

	/** Bỏ qua dòng thiếu trường bắt buộc thay vì làm hỏng cả danh mục. */
	static ServiceItem parseService(JsonNode n) {
		if (!n.isObject()) {
			return null;
		}
		String id = LenientJson.text(n, "service");
		String name = LenientJson.text(n, "name");
		BigDecimal rate = LenientJson.decimal(n, "rate");
		Long min = LenientJson.whole(n, "min");
		Long max = LenientJson.whole(n, "max");
		if (id == null || id.isEmpty() || name == null || rate == null || rate.signum() < 0 || min == null
				|| max == null || min <= 0 || max < min) {
			return null;
		}
		String type = LenientJson.text(n, "type");
		String category = LenientJson.text(n, "category");
		return new ServiceItem(id, name, type == null ? "" : type, category == null ? "" : category, rate, min, max,
				LenientJson.bool(n, "refill"));
	}

	JsonNode call(String action, Map<String, String> params) {
		// Quy tắc cứng: không gọi mạng trong transaction (nhất là transaction có đụng ví).
		if (TransactionSynchronizationManager.isActualTransactionActive()) {
			throw new IllegalStateException("Không được gọi đối tác bên trong transaction");
		}
		if (!props.usable()) {
			throw new PartnerException(PartnerException.Kind.DISABLED, "Đối tác đang tắt hoặc chưa cấu hình key");
		}
		Map<String, String> form = new LinkedHashMap<>();
		form.put("key", props.apiKey());
		form.put("action", action);
		form.putAll(params);
		String body = form.entrySet().stream()
				.map(e -> enc(e.getKey()) + "=" + enc(e.getValue()))
				.collect(Collectors.joining("&"));
		HttpRequest req = HttpRequest.newBuilder(props.baseUrl())
				.timeout(props.readTimeout())
				.header("Content-Type", "application/x-www-form-urlencoded")
				.header("Accept", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(body))
				.build();

		HttpResponse<String> res;
		try {
			res = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
		} catch (HttpConnectTimeoutException | ConnectException e) {
			throw new PartnerException(PartnerException.Kind.CONNECT, "Không kết nối được đối tác: " + mask(e));
		} catch (HttpTimeoutException e) {
			throw new PartnerException(PartnerException.Kind.READ_TIMEOUT, "Hết thời gian chờ phản hồi đối tác");
		} catch (IOException e) {
			throw new PartnerException(PartnerException.Kind.IO_UNCERTAIN, "Lỗi kết nối đối tác: " + mask(e));
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new PartnerException(PartnerException.Kind.CONNECT, "Bị ngắt khi gọi đối tác");
		}

		if (res.statusCode() != 200) {
			throw new PartnerException(PartnerException.Kind.HTTP_STATUS,
					"Đối tác trả HTTP " + res.statusCode() + ": " + mask(res.body()), res.statusCode());
		}
		JsonNode root;
		try {
			root = mapper.readTree(res.body());
		} catch (JacksonException e) {
			throw new PartnerException(PartnerException.Kind.BAD_RESPONSE, "Phản hồi đối tác không phải JSON hợp lệ");
		}
		if (root == null || root.isMissingNode() || root.isNull()) {
			throw new PartnerException(PartnerException.Kind.BAD_RESPONSE, "Phản hồi đối tác rỗng");
		}
		if (root.isObject() && root.has("error")) {
			throw new PartnerException(PartnerException.Kind.PARTNER_ERROR,
					"Đối tác báo lỗi: " + mask(LenientJson.text(root, "error")));
		}
		return root;
	}

	private String mask(Throwable e) {
		return mask(e.getClass().getSimpleName() + (e.getMessage() == null ? "" : " " + e.getMessage()));
	}

	String mask(String s) {
		return KeyMasker.mask(s, props.apiKey());
	}

	private static String enc(String s) {
		return URLEncoder.encode(s, StandardCharsets.UTF_8);
	}
}
