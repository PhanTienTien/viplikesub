package com.viplikesub.order;

import java.net.URI;
import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Chuẩn hoá link trước khi lưu đơn và gửi đối tác. Chỉ đổi dạng chữ, KHÔNG gọi mạng (không mở link rút gọn).
 * <ul>
 * <li>{@code youtu.be/ID} và {@code (www.|m.)youtube.com/watch?v=ID} → {@code https://www.youtube.com/watch?v=ID}: bỏ
 * {@code si}, {@code t}, {@code list}... vì dịch vụ chỉ cần mã video.</li>
 * <li>{@code youtube.com/shorts/ID} giữ nguyên (gói view Shorts có thể cần đúng dạng này).</li>
 * <li>Mọi link khác, và link YouTube không có mã video hợp lệ, giữ nguyên.</li>
 * </ul>
 */
final class OrderLinks {

	static final String YOUTUBE_WATCH = "https://www.youtube.com/watch?v=";

	/** Mã video YouTube: đúng 11 ký tự chữ, số, '-' hoặc '_'. */
	private static final Pattern VIDEO_ID = Pattern.compile("[A-Za-z0-9_-]{11}");

	private OrderLinks() {
	}

	/** {@code link} đã qua kiểm tra http(s) hợp lệ. */
	static String normalize(String link) {
		URI u = URI.create(link);
		String host = u.getHost().toLowerCase(Locale.ROOT);
		String path = u.getRawPath(); // link http(s) có host: không bao giờ null
		String id = null;
		if (host.equals("youtu.be") || host.equals("www.youtu.be")) {
			id = path.replaceFirst("^/", "").replaceFirst("/$", "");
		} else if ((host.equals("youtube.com") || host.equals("www.youtube.com") || host.equals("m.youtube.com"))
				&& (path.equals("/watch") || path.equals("/watch/"))) {
			id = queryParam(u.getRawQuery(), "v");
		}
		return id != null && VIDEO_ID.matcher(id).matches() ? YOUTUBE_WATCH + id : link;
	}

	/** Giá trị đầu tiên của tham số {@code name}; không có thì "" (không khớp mã video). */
	private static String queryParam(String rawQuery, String name) {
		String prefix = name + "=";
		return rawQuery == null ? ""
				: Arrays.stream(rawQuery.split("&")).filter(p -> p.startsWith(prefix)).findFirst()
						.map(p -> p.substring(prefix.length())).orElse("");
	}
}
