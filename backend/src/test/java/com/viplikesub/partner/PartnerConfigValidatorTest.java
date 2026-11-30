package com.viplikesub.partner;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;

import org.junit.jupiter.api.Test;

class PartnerConfigValidatorTest {

	private static final String[] NONE = {};
	private static final String[] TEST = { "test" };
	private static final String[] E2E = { "prod", "e2e" };
	private static final String[] DEV = { "dev" };

	private static void ok(String url, String[] profiles) {
		assertThatCode(() -> PartnerConfigValidator.validate(URI.create(url), profiles)).doesNotThrowAnyException();
	}

	private static void rejected(String url, String[] profiles) {
		assertThatThrownBy(() -> PartnerConfigValidator.validate(URI.create(url), profiles))
				.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void defaultHttpsUrlIsAlwaysAllowed() {
		ok(PartnerProperties.DEFAULT_BASE_URL.toString(), NONE);
		ok(PartnerProperties.DEFAULT_BASE_URL.toString(), DEV);
	}

	@Test
	void overrideOnlyInTestOrE2eAndOnlyLoopback() {
		ok("http://127.0.0.1:8099/api/v2", TEST);
		ok("http://localhost:8099/api/v2", E2E);
		ok("http://[::1]:8099/api/v2", TEST);
		rejected("http://127.0.0.1:8099/api/v2", NONE);
		rejected("http://127.0.0.1:8099/api/v2", DEV);
		rejected("https://other-panel.example/api/v2", TEST);
		rejected("https://127.0.0.1.nip.io/api/v2", TEST);
	}

	@Test
	void plainHttpOnlyForLoopback() {
		rejected("http://smm17.example/api/v2", TEST);
		rejected("http://10.0.0.5/api/v2", TEST);
		rejected("ftp://127.0.0.1/api/v2", TEST);
	}

	@Test
	void malformedUrlIsRejected() {
		rejected("not-a-url", TEST);
	}

	@Test
	void validatorRunsOnStartup() {
		var env = new org.springframework.mock.env.MockEnvironment();
		var bad = new PartnerProperties(URI.create("http://10.1.2.3/api/v2"), true, "k", null, null);
		assertThatThrownBy(() -> new PartnerConfigValidator(bad, env).afterPropertiesSet())
				.isInstanceOf(IllegalStateException.class);
		var good = new PartnerProperties(null, false, "", null, null);
		assertThatCode(() -> new PartnerConfigValidator(good, env).afterPropertiesSet()).doesNotThrowAnyException();
	}

	@Test
	void hostnamesAreNeverTreatedAsLoopbackExceptLocalhost() {
		org.assertj.core.api.Assertions.assertThat(PartnerConfigValidator.isLoopback("::1")).isTrue();
		org.assertj.core.api.Assertions.assertThat(PartnerConfigValidator.isLoopback("[::1]")).isTrue();
		org.assertj.core.api.Assertions.assertThat(PartnerConfigValidator.isLoopback("loopback")).isFalse();
		org.assertj.core.api.Assertions.assertThat(PartnerConfigValidator.isLoopback("fe80::1")).isFalse();
	}

	@Test
	void loopbackDetection() {
		org.assertj.core.api.Assertions.assertThat(PartnerConfigValidator.isLoopback("127.0.0.1")).isTrue();
		org.assertj.core.api.Assertions.assertThat(PartnerConfigValidator.isLoopback("127.1.2.3")).isTrue();
		org.assertj.core.api.Assertions.assertThat(PartnerConfigValidator.isLoopback("LOCALHOST")).isTrue();
		org.assertj.core.api.Assertions.assertThat(PartnerConfigValidator.isLoopback("192.168.1.1")).isFalse();
		org.assertj.core.api.Assertions.assertThat(PartnerConfigValidator.isLoopback("localhost.evil")).isFalse();
	}
}
