package com.viplikesub;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * Server smm17 GIẢ chạy trong tiến trình test, chỉ lắng nghe loopback. Mô phỏng đúng dạng SMM API v2: POST form,
 * key + action, số dạng chuỗi, lỗi {"error"} với HTTP 200, HTTP 500, phản hồi chậm.
 */
public final class FakeSmm17 {

	public static final String KEY = "test-key-S3CRET-0001";

	public record Response(int status, String body, long delayMs) {
		public static Response json(String body) {
			return new Response(200, body, 0);
		}
	}

	private static final FakeSmm17 INSTANCE = new FakeSmm17();

	private final HttpServer server;
	private final Map<String, Response> responses = new ConcurrentHashMap<>();
	private final List<Map<String, String>> requests = new ArrayList<>();
	/** Trạng thái theo mã đơn đối tác, dạng JSON object, cho action=status mặc định. */
	private final Map<String, String> statuses = new ConcurrentHashMap<>();
	private final java.util.concurrent.atomic.AtomicLong nextOrder = new java.util.concurrent.atomic.AtomicLong(900_000);

	private final Map<String, String> refillStatuses = new ConcurrentHashMap<>();
	private final java.util.concurrent.atomic.AtomicLong nextRefill = new java.util.concurrent.atomic.AtomicLong(70_000);

	/** Mã đặc biệt: đóng kết nối không trả gì (mô phỏng mất kết nối SAU khi đã gửi request). */
	public static final int DROP_CONNECTION = -1;

	private FakeSmm17() {
		try {
			server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
		server.createContext("/api/v2", this::handle);
		server.setExecutor(Executors.newCachedThreadPool());
		server.start();
		reset();
	}

	public static FakeSmm17 get() {
		return INSTANCE;
	}

	public String url() {
		return "http://127.0.0.1:" + server.getAddress().getPort() + "/api/v2";
	}

	public void reset() {
		responses.clear();
		statuses.clear();
		refillStatuses.clear();
		synchronized (requests) {
			requests.clear();
		}
		responses.put("balance", Response.json("{\"balance\":\"1500000.50\",\"currency\":\"VND\"}"));
		responses.put("services", Response.json(defaultServices()));
	}

	public void respond(String action, Response response) {
		responses.put(action, response);
	}

	public void services(String json) {
		respond("services", Response.json(json));
	}

	/** Đặt trạng thái cho một mã đơn đối tác, ví dụ status("900001", "Partial", 300). */
	public void status(String partnerOrderId, String status, long remains) {
		statuses.put(partnerOrderId, "{\"charge\":\"1.2345\",\"start_count\":\"100\",\"status\":\"" + status
				+ "\",\"remains\":\"" + remains + "\",\"currency\":\"VND\"}");
	}

	public void refillStatus(String refillId, String status) {
		refillStatuses.put(refillId, status);
	}

	public long countAction(String action, String param, String value) {
		return requests().stream().filter(r -> action.equals(r.get("action")) && value.equals(r.get(param))).count();
	}

	public void statusError(String partnerOrderId) {
		statuses.put(partnerOrderId, "{\"error\":\"Incorrect order ID\"}");
	}

	public List<Map<String, String>> addRequests(String link) {
		return requests().stream().filter(r -> "add".equals(r.get("action")) && link.equals(r.get("link"))).toList();
	}

	public List<Map<String, String>> requests() {
		synchronized (requests) {
			return List.copyOf(requests);
		}
	}

	public long count(String action) {
		return requests().stream().filter(r -> action.equals(r.get("action"))).count();
	}

	public static String defaultServices() {
		return """
				[
				 {"service":1001,"name":"Like Facebook giá rẻ","type":"Default","category":"Facebook Like","rate":"35","min":"100","max":"100000","refill":false},
				 {"service":"1002","name":"Follow TikTok bảo hành","type":"Default","category":"TikTok Follow","rate":120.5,"min":50,"max":50000,"refill":1},
				 {"service":1003,"name":"Bình luận Facebook tuỳ chọn","type":"Custom Comments","category":"Facebook Comment","rate":"2500","min":"10","max":"1000","refill":"false"},
				 {"service":1004,"name":"Gói combo","type":"Package","category":"Facebook Like","rate":"9000","min":"1","max":"1","refill":false}
				]""";
	}

	private void handle(HttpExchange ex) throws IOException {
		Map<String, String> form = parse(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
		synchronized (requests) {
			requests.add(form);
		}
		Response r;
		if (!"POST".equals(ex.getRequestMethod())) {
			r = new Response(405, "", 0);
		} else if (!KEY.equals(form.get("key"))) {
			r = Response.json("{\"error\":\"Invalid API key\"}");
		} else {
			String action = form.getOrDefault("action", "");
			r = responses.get(action);
			if (r == null && action.equals("add")) {
				r = Response.json("{\"order\":" + nextOrder.incrementAndGet() + "}");
			} else if (r == null && action.equals("status")) {
				StringBuilder sb = new StringBuilder("{");
				String[] ids = form.getOrDefault("orders", form.getOrDefault("order", "")).split(",");
				for (int i = 0; i < ids.length; i++) {
					if (i > 0) {
						sb.append(',');
					}
					sb.append('"').append(ids[i]).append("\":")
							.append(statuses.getOrDefault(ids[i], "{\"error\":\"Incorrect order ID\"}"));
				}
				r = Response.json(sb.append('}').toString());
			} else if (r == null && action.equals("refill")) {
				r = Response.json("{\"refill\":" + nextRefill.incrementAndGet() + "}");
			} else if (r == null && action.equals("refill_status")) {
				// Mảng, đúng ví dụ trong tài liệu smm17.
				StringBuilder sb = new StringBuilder("[");
				String[] ids = form.getOrDefault("refills", form.getOrDefault("refill", "")).split(",");
				for (int i = 0; i < ids.length; i++) {
					if (i > 0) {
						sb.append(',');
					}
					String st = refillStatuses.get(ids[i]);
					sb.append("{\"refill\":").append(ids[i]).append(",\"status\":")
							.append(st == null ? "{\"error\":\"Incorrect refill ID\"}" : "\"" + st + "\"").append('}');
				}
				r = Response.json(sb.append(']').toString());
			} else if (r == null) {
				r = Response.json("{\"error\":\"Incorrect request\"}");
			}
		}
		if (r.delayMs() > 0) {
			try {
				Thread.sleep(r.delayMs());
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}
		if (r.status() == DROP_CONNECTION) {
			ex.close(); // không gửi header nào: client thấy kết nối bị đóng
			return;
		}
		byte[] bytes = r.body().getBytes(StandardCharsets.UTF_8);
		ex.getResponseHeaders().add("Content-Type", "application/json");
		ex.sendResponseHeaders(r.status(), bytes.length == 0 ? -1 : bytes.length);
		try (OutputStream os = ex.getResponseBody()) {
			os.write(bytes);
		} catch (IOException ignored) {
			// client đã đóng kết nối (timeout)
		}
	}

	private static Map<String, String> parse(String body) {
		Map<String, String> out = new LinkedHashMap<>();
		if (body.isEmpty()) {
			return out;
		}
		for (String pair : body.split("&")) {
			int i = pair.indexOf('=');
			String k = i < 0 ? pair : pair.substring(0, i);
			String v = i < 0 ? "" : pair.substring(i + 1);
			out.put(URLDecoder.decode(k, StandardCharsets.UTF_8), URLDecoder.decode(v, StandardCharsets.UTF_8));
		}
		return out;
	}

	/** Danh mục lớn: n dịch vụ Default, mã bắt đầu từ startId. */
	public static String bigCatalog(int startId, int n) {
		StringBuilder sb = new StringBuilder("[");
		for (int i = 0; i < n; i++) {
			if (i > 0) {
				sb.append(',');
			}
			int id = startId + i;
			sb.append("{\"service\":").append(id).append(",\"name\":\"Dịch vụ ").append(id)
					.append("\",\"type\":\"Default\",\"category\":\"Nhóm ").append(id % 20)
					.append("\",\"rate\":\"").append(10 + i % 500).append(".5\",\"min\":\"10\",\"max\":\"10000\",\"refill\":")
					.append(i % 2 == 0).append('}');
		}
		return sb.append(']').toString();
	}

	public static Map<String, Object> service(Object id, String name, String type, String rate, long min, long max,
			boolean refill) {
		Map<String, Object> m = new HashMap<>();
		m.put("service", id);
		m.put("name", name);
		m.put("type", type);
		m.put("category", "Test");
		m.put("rate", rate);
		m.put("min", String.valueOf(min));
		m.put("max", String.valueOf(max));
		m.put("refill", refill);
		return m;
	}
}
