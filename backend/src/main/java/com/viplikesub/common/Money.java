package com.viplikesub.common;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Tiện ích tiền VNĐ. Số tiền (số dư, tiền đơn, tiền nạp) luôn scale 2. Không dùng double. */
public final class Money {

	public static final int AMOUNT_SCALE = 2;

	private Money() {
	}

	/** Chuẩn hoá về scale 2; ném lỗi nếu có nhiều hơn 2 số lẻ (không âm thầm làm tròn tiền). */
	public static BigDecimal amount(BigDecimal value) {
		return value.setScale(AMOUNT_SCALE, RoundingMode.UNNECESSARY);
	}

	public static boolean hasAtMostScale(BigDecimal value, int scale) {
		return value.stripTrailingZeros().scale() <= scale;
	}

	public static String str(BigDecimal value) {
		return value == null ? null : value.setScale(AMOUNT_SCALE, RoundingMode.UNNECESSARY).toPlainString();
	}
}
