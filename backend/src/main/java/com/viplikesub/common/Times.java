package com.viplikesub.common;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

/** Mọi thời điểm lưu DB là giờ UTC (LocalDateTime), trả ra API dạng ISO-8601 có hậu tố Z. */
public final class Times {

	private Times() {
	}

	public static LocalDateTime now() {
		return LocalDateTime.now(ZoneOffset.UTC);
	}

	public static String iso(LocalDateTime utc) {
		return utc == null ? null : utc.atOffset(ZoneOffset.UTC).toString();
	}
}
