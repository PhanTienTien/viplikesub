package com.viplikesub.common;

import java.net.InetAddress;
import java.net.URI;
import java.util.Arrays;
import java.util.Set;

/**
 * Quy tắc cho địa chỉ dịch vụ bên ngoài (smm17, Telegram): địa chỉ cố định trong cấu hình; chỉ profile test / e2e được trỏ
 * sang server giả và chỉ khi đó là loopback; http chỉ cho loopback.
 */
public final class UrlPolicy {

	public static final Set<String> OVERRIDE_PROFILES = Set.of("test", "e2e");

	private UrlPolicy() {
	}

	public static void validate(URI url, URI defaultUrl, String[] activeProfiles, String property) {
		String scheme = url.getScheme();
		String host = url.getHost();
		if (host == null || scheme == null) {
			throw new IllegalStateException(property + " không hợp lệ");
		}
		boolean loopback = isLoopback(host);
		if (!"https".equals(scheme) && !("http".equals(scheme) && loopback)) {
			throw new IllegalStateException(property + " phải dùng https (http chỉ cho loopback khi test)");
		}
		if (!url.equals(defaultUrl)) {
			boolean overrideProfile = Arrays.stream(activeProfiles).anyMatch(OVERRIDE_PROFILES::contains);
			if (!overrideProfile || !loopback) {
				throw new IllegalStateException("Không được đổi " + property + " ngoài profile test/e2e trỏ tới loopback");
			}
		}
	}

	public static boolean isLoopback(String host) {
		if ("localhost".equalsIgnoreCase(host)) {
			return true;
		}
		String h = host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : host;
		// Chỉ chấp nhận địa chỉ IP dạng chữ số, không phân giải DNS.
		if (!h.matches("[0-9.]+") && !h.contains(":")) {
			return false;
		}
		try {
			return InetAddress.getByName(h).isLoopbackAddress();
		} catch (Exception e) {
			return false;
		}
	}
}
