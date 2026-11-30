package com.viplikesub.partner;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/** Che API key trong mọi chuỗi đi ra log, DB, Telegram, phản hồi API. */
public final class KeyMasker {

	public static final String MASK = "***";
	static final int MAX_LENGTH = 500;

	private KeyMasker() {
	}

	public static String mask(String text, String key) {
		if (text == null) {
			return null;
		}
		String out = text;
		if (key != null && !key.isEmpty()) {
			out = out.replace(key, MASK);
			String encoded = URLEncoder.encode(key, StandardCharsets.UTF_8);
			if (!encoded.equals(key)) {
				out = out.replace(encoded, MASK);
			}
		}
		return out.length() > MAX_LENGTH ? out.substring(0, MAX_LENGTH) + "…" : out;
	}
}
