package com.viplikesub.partner.fx;

import java.net.URI;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Nguồn tỷ giá USD. Địa chỉ cố định, không cần key; chỉ test / e2e được trỏ sang loopback. */
@ConfigurationProperties(prefix = "partner.fx")
public record FxProperties(URI baseUrl, Duration timeout) {

	public static final URI DEFAULT_BASE_URL = URI
			.create("https://portal.vietcombank.com.vn/Usercontrols/TVPortal.TyGia/pXML.aspx");

	public FxProperties {
		baseUrl = baseUrl == null ? DEFAULT_BASE_URL : baseUrl;
		timeout = timeout == null ? Duration.ofSeconds(15) : timeout;
	}
}
