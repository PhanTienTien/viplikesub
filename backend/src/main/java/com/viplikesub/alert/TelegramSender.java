package com.viplikesub.alert;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.viplikesub.common.UrlPolicy;
import com.viplikesub.partner.KeyMasker;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Gửi tin nhắn Telegram cho admin. Không gọi trong transaction. Token không bao giờ xuất hiện trong chuỗi trả ra. */
@Component
public class TelegramSender implements InitializingBean {

	/** {@code rateLimited}: Telegram trả HTTP 429 (gửi quá nhanh), nên chờ rồi gửi lại, không tính là lỗi. */
	public record Result(boolean ok, String error, boolean rateLimited) {

		static Result success() {
			return new Result(true, null, false);
		}

		static Result failure(String error) {
			return new Result(false, error, false);
		}
	}

	private final TelegramProperties props;
	private final ObjectMapper mapper;
	private final Environment env;
	private final HttpClient http;

	public TelegramSender(TelegramProperties props, ObjectMapper mapper, Environment env) {
		this.props = props;
		this.mapper = mapper;
		this.env = env;
		this.http = HttpClient.newBuilder().connectTimeout(props.timeout())
				.followRedirects(HttpClient.Redirect.NEVER).build();
	}

	@Override
	public void afterPropertiesSet() {
		UrlPolicy.validate(props.baseUrl(), TelegramProperties.DEFAULT_BASE_URL, env.getActiveProfiles(),
				"alert.telegram.base-url");
	}

	public boolean configured() {
		return props.configured();
	}

	public Result send(String text) {
		if (TransactionSynchronizationManager.isActualTransactionActive()) {
			throw new IllegalStateException("Không được gửi Telegram bên trong transaction");
		}
		if (!props.configured()) {
			return Result.failure("Chưa cấu hình TELEGRAM_BOT_TOKEN / TELEGRAM_CHAT_ID");
		}
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("chat_id", props.chatId());
		body.put("text", text.length() > 4000 ? text.substring(0, 3999) + "…" : text);
		body.put("disable_web_page_preview", true);
		String base = props.baseUrl().toString().replaceAll("/+$", "");
		try {
			HttpRequest req = HttpRequest.newBuilder(URI.create(base + "/bot" + props.botToken() + "/sendMessage"))
					.timeout(props.timeout())
					.header("Content-Type", "application/json")
					.POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)))
					.build();
			HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
			if (res.statusCode() == 429) {
				return new Result(false, mask("Telegram báo gửi quá nhanh (HTTP 429): " + res.body()), true);
			}
			if (res.statusCode() != 200) {
				return Result.failure(mask("Telegram trả HTTP " + res.statusCode() + ": " + res.body()));
			}
			JsonNode root = mapper.readTree(res.body());
			if (root == null || !root.path("ok").asBoolean(false)) {
				return Result.failure(mask("Telegram từ chối: " + res.body()));
			}
			return Result.success();
		} catch (IOException e) {
			return Result.failure(mask("Lỗi kết nối Telegram: " + e.getClass().getSimpleName()));
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return Result.failure("Bị ngắt khi gửi Telegram");
		} catch (RuntimeException e) {
			return Result.failure(mask("Lỗi gửi Telegram: " + e.getClass().getSimpleName()));
		}
	}

	String mask(String s) {
		return KeyMasker.mask(s, props.botToken());
	}
}
