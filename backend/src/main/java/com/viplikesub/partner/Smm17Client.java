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
			throw new PartnerException(PartnerException.Kind.CONNECT, "Lỗi kết nối đối tác: " + mask(e));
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
