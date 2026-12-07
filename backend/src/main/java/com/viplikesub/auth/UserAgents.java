package com.viplikesub.auth;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Đổi chuỗi User-Agent thành mô tả ngắn cho người đọc, VD "Chrome 131 · Windows", "Safari 17 · iPhone". Chỉ để hiển
 * thị trong lịch sử đăng nhập, không dùng cho bảo mật (client tự khai, có thể giả). Không nhận ra → "Không rõ".
 */
public final class UserAgents {

	static final String UNKNOWN = "Không rõ";

	private record Browser(String name, Pattern version) {
	}

	/** Thứ tự quan trọng: Edge / Cốc Cốc / Opera / Samsung đều chứa "Chrome/", Chrome chứa "Safari/". */
	private static final List<Browser> BROWSERS = List.of(
			new Browser("Edge", Pattern.compile("Edg(?:e|A|iOS)?/([0-9]+)")),
			new Browser("Cốc Cốc", Pattern.compile("coc_coc_browser/([0-9]+)")),
			new Browser("Opera", Pattern.compile("(?:OPR|OPT)/([0-9]+)")),
			new Browser("Samsung Internet", Pattern.compile("SamsungBrowser/([0-9]+)")),
			new Browser("Firefox", Pattern.compile("(?:Firefox|FxiOS)/([0-9]+)")),
			new Browser("Chrome", Pattern.compile("(?:Chrome|CriOS)/([0-9]+)")),
			new Browser("Safari", Pattern.compile("Version/([0-9]+)[^ ]* (?:Mobile/[^ ]+ )?Safari/")),
			new Browser("curl", Pattern.compile("^curl/([0-9]+)")));

	private UserAgents() {
	}

	public static String describe(String ua) {
		if (ua == null || ua.isBlank()) {
			return UNKNOWN;
		}
		String browser = browser(ua);
		String os = os(ua);
		String out = browser == null && os == null ? UNKNOWN
				: browser == null ? os : os == null ? browser : browser + " · " + os;
		return out.length() > 100 ? out.substring(0, 100) : out;
	}

	private static String browser(String ua) {
		for (Browser b : BROWSERS) {
			Matcher m = b.version().matcher(ua);
			if (m.find()) {
				return b.name() + " " + m.group(1);
			}
		}
		return null;
	}

	private static String os(String ua) {
		if (ua.contains("iPhone")) {
			return "iPhone";
		}
		if (ua.contains("iPad")) {
			return "iPad";
		}
		if (ua.contains("Android")) {
			return "Android";
		}
		if (ua.contains("Windows")) {
			return "Windows";
		}
		if (ua.contains("CrOS")) {
			return "ChromeOS";
		}
		if (ua.contains("Mac OS X") || ua.contains("Macintosh")) {
			return "macOS";
		}
		if (ua.contains("Linux")) {
			return "Linux";
		}
		return null;
	}
}
