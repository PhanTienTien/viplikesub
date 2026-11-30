package com.viplikesub;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/** Server Telegram GIẢ (loopback) cho test: nhận POST /bot&lt;token&gt;/sendMessage, ghi lại thân request. */
public final class FakeTelegram {

	public static final String TOKEN = "123456:TEST-BOT-TOKEN-S3CRET";
	public static final String CHAT = "-100123";

	private static final FakeTelegram INSTANCE = new FakeTelegram();

	private final HttpServer server;
	private final List<String> bodies = new ArrayList<>();
	private volatile int status = 200;
	private volatile String body = "{\"ok\":true,\"result\":{}}";
	private volatile long delayMs = 0;

	private FakeTelegram() {
		try {
			server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
		server.createContext("/", this::handle);
		server.setExecutor(Executors.newCachedThreadPool());
		server.start();
	}

	public static FakeTelegram get() {
		return INSTANCE;
	}

	public String url() {
		return "http://127.0.0.1:" + server.getAddress().getPort();
	}

	public void reset() {
		status = 200;
		body = "{\"ok\":true,\"result\":{}}";
		delayMs = 0;
		synchronized (bodies) {
			bodies.clear();
		}
	}

	public void respond(int status, String body, long delayMs) {
		this.status = status;
		this.body = body;
		this.delayMs = delayMs;
	}

	public List<String> messages() {
		synchronized (bodies) {
			return List.copyOf(bodies);
		}
	}

	private void handle(HttpExchange ex) throws IOException {
		String req = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
		boolean rightPath = ex.getRequestURI().getPath().equals("/bot" + TOKEN + "/sendMessage");
		synchronized (bodies) {
			bodies.add(rightPath ? req : "WRONG PATH " + ex.getRequestURI().getPath());
		}
		if (delayMs > 0) {
			try {
				Thread.sleep(delayMs);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		ex.sendResponseHeaders(status, bytes.length);
		try (OutputStream os = ex.getResponseBody()) {
			os.write(bytes);
		} catch (IOException ignored) {
			// client đã ngắt
		}
	}
}
