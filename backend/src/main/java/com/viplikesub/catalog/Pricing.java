package com.viplikesub.catalog;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;

/**
 * Quy tắc giá. GIẢ ĐỊNH (xác nhận bằng đơn thật ở CP7): {@code rate} của smm17 là giá VNĐ cho {@value #RATE_PER} đơn vị.
 * Giá bán lưu THEO ĐƠN VỊ; làm tròn LÊN 0,01đ, không bao giờ làm tròn lên 1đ.
 */
public final class Pricing {

	/** rate của smm17 tính trên 1000 đơn vị (giả định). */
	public static final int RATE_PER = 1000;
	public static final int SELL_SCALE = 2;
	public static final int COST_SCALE = 9;
	public static final BigDecimal DEFAULT_MARGIN_PERCENT = new BigDecimal("30");
	public static final BigDecimal MAX_MARGIN_PERCENT = new BigDecimal("500");

	private static final BigDecimal HUNDRED = new BigDecimal("100");

	private Pricing() {
	}

	/** Giá vốn một đơn vị = rate / 1000. */
	public static BigDecimal costPerUnit(BigDecimal rate) {
		return rate.divide(BigDecimal.valueOf(RATE_PER), COST_SCALE, RoundingMode.UNNECESSARY);
	}

	/** Giá bán một đơn vị khi nhập = làm tròn LÊN 0,01đ của rate / 1000 × (1 + lãi%). */
	public static BigDecimal sellUnitPrice(BigDecimal rate, BigDecimal marginPercent) {
		if (marginPercent.signum() < 0 || marginPercent.compareTo(MAX_MARGIN_PERCENT) > 0) {
			throw new IllegalArgumentException("Lãi phải trong khoảng 0–500%");
		}
		BigDecimal factor = BigDecimal.ONE.add(marginPercent.divide(HUNDRED));
		BigDecimal raw = costPerUnit(rate).multiply(factor);
		BigDecimal price = raw.setScale(SELL_SCALE, RoundingMode.CEILING);
		// Dịch vụ giá vốn 0 vẫn phải có giá bán dương (ràng buộc DB unit_price > 0).
		return price.signum() == 0 ? new BigDecimal("0.01") : price;
	}

	/** Giá bán thấp nhất của gói: min(giá chung, mọi giá theo cấp). */
	public static BigDecimal lowest(BigDecimal basePrice, Collection<BigDecimal> tierPrices) {
		BigDecimal min = basePrice;
		for (BigDecimal p : tierPrices) {
			if (p.compareTo(min) < 0) {
				min = p;
			}
		}
		return min;
	}

	/** % lãi thực tế so với giá vốn (null nếu giá vốn = 0). */
	public static BigDecimal marginPercent(BigDecimal sellPrice, BigDecimal costPerUnit) {
		if (costPerUnit.signum() == 0) {
			return null;
		}
		return sellPrice.subtract(costPerUnit).multiply(HUNDRED).divide(costPerUnit, 1, RoundingMode.FLOOR);
	}
}
