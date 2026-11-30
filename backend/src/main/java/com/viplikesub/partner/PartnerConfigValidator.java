package com.viplikesub.partner;

import java.net.InetAddress;
import java.net.URI;
import java.util.Arrays;
import java.util.Set;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Chặn khởi động khi cấu hình đối tác không an toàn:
 * <ul>
 * <li>địa chỉ khác mặc định chỉ được phép ở profile test / e2e và phải là loopback (server giả);</li>
 * <li>http chỉ được phép với loopback.</li>
 * </ul>
 */
@Component
public class PartnerConfigValidator implements InitializingBean {

	static final Set<String> OVERRIDE_PROFILES = Set.of("test", "e2e");

	private final PartnerProperties props;
	private final Environment env;

	public PartnerConfigValidator(PartnerProperties props, Environment env) {
		this.props = props;
		this.env = env;
	}

	@Override
	public void afterPropertiesSet() {
		validate(props.baseUrl(), env.getActiveProfiles());
	}

	static void validate(URI url, String[] activeProfiles) {
		String scheme = url.getScheme();
		String host = url.getHost();
		if (host == null || scheme == null) {
			throw new IllegalStateException("partner.smm17.base-url không hợp lệ");
		}
		boolean loopback = isLoopback(host);
		if (!"https".equals(scheme) && !("http".equals(scheme) && loopback)) {
			throw new IllegalStateException("partner.smm17.base-url phải dùng https (http chỉ cho loopback khi test)");
		}
		if (!url.equals(PartnerProperties.DEFAULT_BASE_URL)) {
			boolean overrideProfile = Arrays.stream(activeProfiles).anyMatch(OVERRIDE_PROFILES::contains);
			if (!overrideProfile || !loopback) {
				throw new IllegalStateException(
						"Không được đổi partner.smm17.base-url ngoài profile test/e2e trỏ tới loopback");
			}
		}
	}

	static boolean isLoopback(String host) {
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
