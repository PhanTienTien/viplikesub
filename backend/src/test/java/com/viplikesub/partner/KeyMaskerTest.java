package com.viplikesub.partner;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class KeyMaskerTest {

	@Test
	void masksPlainAndUrlEncodedKey() {
		assertThat(KeyMasker.mask("key=ab+c/d&x", "ab+c/d")).isEqualTo("key=***&x");
		assertThat(KeyMasker.mask("key=ab%2Bc%2Fd&x", "ab+c/d")).isEqualTo("key=***&x");
		assertThat(KeyMasker.mask("a SECRET b SECRET", "SECRET")).isEqualTo("a *** b ***");
	}

	@Test
	void handlesNullAndEmpty() {
		assertThat(KeyMasker.mask(null, "k")).isNull();
		assertThat(KeyMasker.mask("text", "")).isEqualTo("text");
		assertThat(KeyMasker.mask("text", null)).isEqualTo("text");
	}

	@Test
	void truncatesLongText() {
		String masked = KeyMasker.mask("x".repeat(2000), "k");
		assertThat(masked).hasSize(KeyMasker.MAX_LENGTH + 1).endsWith("…");
		assertThat(KeyMasker.mask("x".repeat(KeyMasker.MAX_LENGTH), "k")).hasSize(KeyMasker.MAX_LENGTH);
	}
}
