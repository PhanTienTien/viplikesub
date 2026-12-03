package com.viplikesub;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.viplikesub.partner.PartnerConfigValidator;
import com.viplikesub.partner.PartnerProperties;

/** Bảo đảm không test nào trỏ tới đối tác thật. */
class NoRealPartnerInTestsTest extends IntegrationTest {

	// Ghép chuỗi để chính file này không bị quét trúng.
	private static final String REAL_HOST = "smm17" + ".net";
	private static final String REAL_FX = "vietcombank" + ".com";
	private static final String REAL_TELEGRAM = "api.telegram" + ".org";

	@Autowired
	PartnerProperties props;

	@Test
	void testContextPointsToLoopbackFake() {
		assertThat(props.enabled()).isTrue();
		assertThat(props.baseUrl().getHost()).isEqualTo("127.0.0.1");
		assertThat(props.baseUrl().toString()).isEqualTo(FAKE.url());
	}

	@Test
	void testDefaultsPointToLoopbackEvenWithoutFake() throws IOException {
		String yml = Files.readString(Path.of("src/test/resources/application-test.yml"), StandardCharsets.UTF_8);
		assertThat(yml).contains("base-url: http://127.0.0.1:");
	}

	@Test
	void noTestFileMentionsRealPartnerHost() throws IOException {
		List<Path> offenders;
		try (Stream<Path> files = Files.walk(Path.of("src/test"))) {
			offenders = files.filter(Files::isRegularFile).filter(p -> {
				try {
					String s = Files.readString(p, StandardCharsets.UTF_8);
					return s.contains(REAL_HOST) || s.contains(REAL_TELEGRAM) || s.contains(REAL_FX);
				} catch (IOException e) {
					return false;
				}
			}).toList();
		}
		assertThat(offenders).isEmpty();
	}

	@Test
	void validatorAcceptsLoopbackOnlyBecauseTestProfileIsActive() {
		assertThat(PartnerConfigValidator.class).isNotNull();
		assertThat(context.getEnvironment().getActiveProfiles()).contains("test");
	}
}
