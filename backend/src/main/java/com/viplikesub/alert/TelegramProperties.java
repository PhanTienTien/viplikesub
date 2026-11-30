package com.viplikesub.alert;

import java.net.URI;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Token / chat id chỉ từ biến môi trường. Địa chỉ API cố định; chỉ test / e2e được trỏ sang loopback. */
@ConfigurationProperties(prefix = "alert.telegram")
public record TelegramProperties(URI baseUrl, String botToken, String chatId, Duration timeout) {

	public static final URI DEFAULT_BASE_URL = URI.create("https://api.telegram.org");

	public TelegramProperties {
		baseUrl = baseUrl == null ? DEFAULT_BASE_URL : baseUrl;
		botToken = botToken == null ? "" : botToken.trim();
		chatId = chatId == null ? "" : chatId.trim();
		timeout = timeout == null ? Duration.ofSeconds(10) : timeout;
	}

	public boolean configured() {
		return !botToken.isEmpty() && !chatId.isEmpty();
	}

	@Override
	public String toString() {
		return "TelegramProperties[baseUrl=" + baseUrl + ", configured=" + configured() + "]";
	}
}
