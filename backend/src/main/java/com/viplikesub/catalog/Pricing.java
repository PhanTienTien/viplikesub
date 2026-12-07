package com.viplikesub.catalog;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;

/**
 * Quy tắc giá. {@code rate} của smm17 là giá theo tiền tệ đối tác (USD) cho {@value #RATE_PER} đơn vị. Đã xác nhận ở CP7
 * (2026-12-07) bằng 2 đơn thật: {@code charge} = rate × quantity / 1000 (dịch vụ 1429 và 1664). {@code vndPer} = 1 đơn vị tiền tệ đối tác đổi ra bao nhiêu VNĐ.
 * Giá bán lưu THEO ĐƠN VỊ; làm tròn LÊN 0,01đ, không bao giờ làm tròn lên 1đ.
 */
public final class Pricing {

	/** rate của smm17 tính trên 1000 đơn vị (đã xác nhận bằng đơn thật ở CP7). */
	public static final int RATE_PER = 1000;
	public static final int SELL_SCALE = 2;
	public static final int COST_SCALE = 9;
	public static final BigDecimal DEFAULT_MARGIN_PERCENT = new BigDecimal("30");
	public static final BigDecimal MAX_MARGIN_PERCENT = new BigDecimal("500");

	private static final BigDecimal HUNDRED = new BigDecimal("100");

	private Pricing() {
	}

	/** Giá vốn VNĐ một đơn vị = rate × tỷ giá / 1000, làm tròn LÊN (không bao giờ thấp hơn thực tế). */
	public static BigDecimal costPerUnit(BigDecimal rate, BigDecimal vndPer) {
		if (vndPer.signum() <= 0) {
			throw new IllegalArgumentException("Tỷ giá phải lớn hơn 0");
		}
		return rate.multiply(vndPer).divide(BigDecimal.valueOf(RATE_PER), COST_SCALE, RoundingMode.CEILING);
	}

	/** Giá bán một đơn vị khi nhập = làm tròn LÊN 0,01đ của rate × tỷ giá / 1000 × (1 + lãi%). */
	public static BigDecimal sellUnitPrice(BigDecimal rate, BigDecimal vndPer, BigDecimal marginPercent) {
		if (marginPercent.signum() < 0 || marginPercent.compareTo(MAX_MARGIN_PERCENT) > 0) {
			throw new IllegalArgumentException("Lãi phải trong khoảng 0–500%");
		}
		BigDecimal factor = BigDecimal.ONE.add(marginPercent.divide(HUNDRED));
		BigDecimal raw = costPerUnit(rate, vndPer).multiply(factor);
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
