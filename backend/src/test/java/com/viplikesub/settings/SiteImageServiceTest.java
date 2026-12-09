package com.viplikesub.settings;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Nhận dạng loại ảnh theo byte đầu, kể cả file vừa đúng bằng chữ ký. */
class SiteImageServiceTest {

	private static byte[] bytes(int... v) {
		byte[] b = new byte[v.length];
		for (int i = 0; i < v.length; i++) {
			b[i] = (byte) v[i];
		}
		return b;
	}

	@Test
	void detectsSignatureEvenWhenFileIsExactlyThatLong() {
		assertThat(SiteImageService.detect(bytes(0xFF, 0xD8, 0xFF))).contains("image/jpeg");
		assertThat(SiteImageService.detect(bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))).contains("image/png");
		assertThat(SiteImageService.detect(bytes('R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P')))
				.contains("image/webp");
	}

	@Test
	void rejectsTooShortOrUnknownData() {
		assertThat(SiteImageService.detect(bytes(0xFF, 0xD8))).isEmpty();
		assertThat(SiteImageService.detect(bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A))).isEmpty();
		assertThat(SiteImageService.detect(bytes('R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B'))).isEmpty();
		assertThat(SiteImageService.detect("<svg></svg>".getBytes())).isEmpty();
		assertThat(SiteImageService.detect(new byte[0])).isEmpty();
	}
}
