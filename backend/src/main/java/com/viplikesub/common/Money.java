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

	/** Giá THEO ĐƠN VỊ dạng chuỗi: tối thiểu 2 số lẻ, bỏ số 0 thừa ("0.0500" → "0.05", "0.0525" → "0.0525"). */
	public static String unit(BigDecimal value) {
		if (value == null) {
			return null;
		}
		BigDecimal s = value.stripTrailingZeros();
		return (s.scale() < AMOUNT_SCALE ? s.setScale(AMOUNT_SCALE) : s).toPlainString();
	}

	public static String str(BigDecimal value) {
		return value == null ? null : value.setScale(AMOUNT_SCALE, RoundingMode.UNNECESSARY).toPlainString();
	}
}
