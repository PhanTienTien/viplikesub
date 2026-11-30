package com.viplikesub.partner;

import java.net.URI;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import com.viplikesub.common.UrlPolicy;

/**
 * Chặn khởi động khi cấu hình đối tác không an toàn:
 * <ul>
 * <li>địa chỉ khác mặc định chỉ được phép ở profile test / e2e và phải là loopback (server giả);</li>
 * <li>http chỉ được phép với loopback.</li>
 * </ul>
 */
@Component
public class PartnerConfigValidator implements InitializingBean {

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
		UrlPolicy.validate(url, PartnerProperties.DEFAULT_BASE_URL, activeProfiles, "partner.smm17.base-url");
	}

	static boolean isLoopback(String host) {
		return UrlPolicy.isLoopback(host);
	}
}
