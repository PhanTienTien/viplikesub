package com.viplikesub.order;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Chuẩn hoá link YouTube về https://www.youtube.com/watch?v=ID; mọi link khác giữ nguyên. */
class OrderLinksTest {

	private static final String WATCH = "https://www.youtube.com/watch?v=ZqdAL4utezs";

	@ParameterizedTest
	@ValueSource(strings = {
			"https://youtu.be/ZqdAL4utezs",
			"https://youtu.be/ZqdAL4utezs/",
			"https://youtu.be/ZqdAL4utezs?si=Ab12Cd34Ef56Gh78",
			"https://youtu.be/ZqdAL4utezs?si=Ab12Cd34Ef56Gh78&t=42",
			"http://youtu.be/ZqdAL4utezs",
			"https://www.youtu.be/ZqdAL4utezs",
			"https://YOUTU.BE/ZqdAL4utezs",
			"https://youtu.be/ZqdAL4utezs#t=1m",
			"https://www.youtube.com/watch?v=ZqdAL4utezs",
			"https://www.youtube.com/watch?v=ZqdAL4utezs&t=30s",
			"https://www.youtube.com/watch?t=30s&v=ZqdAL4utezs&list=PL123&index=2",
			"https://www.youtube.com/watch/?v=ZqdAL4utezs",
			"https://youtube.com/watch?v=ZqdAL4utezs",
			"https://m.youtube.com/watch?v=ZqdAL4utezs&feature=share",
			"http://m.youtube.com/watch?v=ZqdAL4utezs",
			"https://WWW.YouTube.com/watch?v=ZqdAL4utezs",
	})
	void youtubeVideoLinksBecomeCanonicalWatchLinks(String link) {
		assertThat(OrderLinks.normalize(link)).isEqualTo(WATCH);
	}

	@ParameterizedTest
	@ValueSource(strings = {
			// Shorts, kênh, playlist: giữ nguyên.
			"https://www.youtube.com/shorts/ZqdAL4utezs",
			"https://youtube.com/shorts/ZqdAL4utezs?si=abc",
			"https://www.youtube.com/@kenh-cua-toi",
			"https://www.youtube.com/playlist?list=PL1234567890",
			"https://music.youtube.com/watch?v=ZqdAL4utezs",
			// Không có mã video hợp lệ (11 ký tự): giữ nguyên để admin thấy đúng cái khách nhập.
			"https://youtu.be/",
			"https://youtu.be/ZqdAL4utez",
			"https://youtu.be/ZqdAL4utezs1",
			"https://youtu.be/ZqdAL4utez!",
			"https://youtu.be/abc/ZqdAL4utezs",
			"https://www.youtube.com/watch",
			"https://www.youtube.com/watch?v=",
			"https://www.youtube.com/watch?vv=ZqdAL4utezs",
			"https://www.youtube.com/watch?=ZqdAL4utezs",
			"https://www.youtube.com/watchx?v=ZqdAL4utezs",
			"https://www.youtube.com/embed/ZqdAL4utezs",
			// Nền tảng khác, kể cả tên miền giống.
			"https://www.facebook.com/reel/1724060082206398",
			"https://www.facebook.com/share/v/19ZbVvZUXq/",
			"https://www.tiktok.com/@ten/video/7300000000000000000",
			"https://notyoutu.be/ZqdAL4utezs",
			"https://youtube.com.evil.example/watch?v=ZqdAL4utezs",
			"https://youtu.be.example/ZqdAL4utezs",
	})
	void otherLinksAreKeptAsIs(String link) {
		assertThat(OrderLinks.normalize(link)).isEqualTo(link);
	}

	@ParameterizedTest
	@CsvSource({
			"https://youtu.be/a_b-C9d8E7f, https://www.youtube.com/watch?v=a_b-C9d8E7f",
			"https://youtu.be/-----------, https://www.youtube.com/watch?v=-----------",
	})
	void idKeepsCaseDashAndUnderscore(String link, String expected) {
		assertThat(OrderLinks.normalize(link)).isEqualTo(expected);
	}
}
