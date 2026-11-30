package com.viplikesub.partner;

import java.net.URI;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Cấu hình smm17. API key CHỈ đến từ biến môi trường SMM17_API_KEY. Địa chỉ API cố định trong application.yml; chỉ
 * profile test / e2e được trỏ sang server giả loopback (xem {@link PartnerConfigValidator}).
 */
@ConfigurationProperties(prefix = "partner.smm17")
public record PartnerProperties(URI baseUrl, boolean enabled, String apiKey, Duration connectTimeout,
		Duration readTimeout) {

	public static final URI DEFAULT_BASE_URL = URI.create("https://smm17.net/api/v2");

	public PartnerProperties {
		baseUrl = baseUrl == null ? DEFAULT_BASE_URL : baseUrl;
		apiKey = apiKey == null ? "" : apiKey.trim();
		connectTimeout = connectTimeout == null ? Duration.ofSeconds(5) : connectTimeout;
		readTimeout = readTimeout == null ? Duration.ofSeconds(30) : readTimeout;
	}

	/** Có thể gọi đối tác: đang bật VÀ có key. */
	public boolean usable() {
		return enabled && !apiKey.isEmpty();
	}

	@Override
	public String toString() {
		// Không bao giờ in key.
		return "PartnerProperties[baseUrl=" + baseUrl + ", enabled=" + enabled + ", keyConfigured=" + !apiKey.isEmpty()
				+ "]";
	}
}
