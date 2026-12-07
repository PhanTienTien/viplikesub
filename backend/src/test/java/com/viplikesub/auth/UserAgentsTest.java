package com.viplikesub.auth;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class UserAgentsTest {

	@Test
	void commonDesktopBrowsers() {
		assertThat(UserAgents.describe("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) "
				+ "Chrome/131.0.0.0 Safari/537.36")).isEqualTo("Chrome 131 · Windows");
		assertThat(UserAgents.describe("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) "
				+ "Chrome/131.0.0.0 Safari/537.36 Edg/131.0.2903.86")).isEqualTo("Edge 131 · Windows");
		assertThat(UserAgents.describe("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) "
				+ "coc_coc_browser/131.0.268 Chrome/125.0.0.0 Safari/537.36")).isEqualTo("Cốc Cốc 131 · Windows");
		assertThat(UserAgents.describe("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) "
				+ "Chrome/130.0.0.0 Safari/537.36 OPR/115.0.0.0")).isEqualTo("Opera 115 · Windows");
		assertThat(UserAgents.describe("Mozilla/5.0 (Macintosh; Intel Mac OS X 10.15; rv:133.0) Gecko/20100101 Firefox/133.0"))
				.isEqualTo("Firefox 133 · macOS");
		assertThat(UserAgents.describe("Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 "
				+ "(KHTML, like Gecko) Version/18.1 Safari/605.1.15")).isEqualTo("Safari 18 · macOS");
		assertThat(UserAgents.describe("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) "
				+ "Chrome/131.0.0.0 Safari/537.36")).isEqualTo("Chrome 131 · Linux");
		assertThat(UserAgents.describe("Mozilla/5.0 (X11; CrOS x86_64 14541.0.0) AppleWebKit/537.36 (KHTML, like Gecko) "
				+ "Chrome/131.0.0.0 Safari/537.36")).isEqualTo("Chrome 131 · ChromeOS");
	}

	@Test
	void commonMobileBrowsers() {
		assertThat(UserAgents.describe("Mozilla/5.0 (iPhone; CPU iPhone OS 18_1 like Mac OS X) AppleWebKit/605.1.15 "
				+ "(KHTML, like Gecko) Version/18.1 Mobile/15E148 Safari/604.1")).isEqualTo("Safari 18 · iPhone");
		assertThat(UserAgents.describe("Mozilla/5.0 (iPhone; CPU iPhone OS 18_1 like Mac OS X) AppleWebKit/605.1.15 "
				+ "(KHTML, like Gecko) CriOS/131.0.6778.73 Mobile/15E148 Safari/604.1")).isEqualTo("Chrome 131 · iPhone");
		assertThat(UserAgents.describe("Mozilla/5.0 (iPad; CPU OS 17_0 like Mac OS X) AppleWebKit/605.1.15 "
				+ "(KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1")).isEqualTo("Safari 17 · iPad");
		assertThat(UserAgents.describe("Mozilla/5.0 (Linux; Android 14; SM-S918B) AppleWebKit/537.36 (KHTML, like Gecko) "
				+ "SamsungBrowser/26.0 Chrome/122.0.0.0 Mobile Safari/537.36")).isEqualTo("Samsung Internet 26 · Android");
		assertThat(UserAgents.describe("Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) "
				+ "Chrome/131.0.0.0 Mobile Safari/537.36")).isEqualTo("Chrome 131 · Android");
	}

	@Test
	void unknownBlankAndOddInputs() {
		assertThat(UserAgents.describe(null)).isEqualTo(UserAgents.UNKNOWN);
		assertThat(UserAgents.describe("")).isEqualTo(UserAgents.UNKNOWN);
		assertThat(UserAgents.describe("   ")).isEqualTo(UserAgents.UNKNOWN);
		assertThat(UserAgents.describe("some-bot")).isEqualTo(UserAgents.UNKNOWN);
		assertThat(UserAgents.describe("curl/8.5.0")).isEqualTo("curl 8");
		assertThat(UserAgents.describe("Mozilla/5.0 (Windows NT 10.0)")).isEqualTo("Windows");
		assertThat(UserAgents.describe("Chrome/1" + "9".repeat(300))).hasSizeLessThanOrEqualTo(100).startsWith("Chrome 1");
	}
}
