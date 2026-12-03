package com.viplikesub.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;

class PricingTest {

	private static BigDecimal d(String s) {
		return new BigDecimal(s);
	}

	@Test
	void ratePerThousandIsAssumed() {
		assertThat(Pricing.RATE_PER).isEqualTo(1000);
		assertThat(Pricing.costPerUnit(d("35"), BigDecimal.ONE)).isEqualByComparingTo("0.035");
		assertThat(Pricing.costPerUnit(d("120.5"), BigDecimal.ONE)).isEqualByComparingTo("0.1205");
	}

	@Test
	void sellPriceRoundsUpToOneHundredthOfDong() {
		// 35 / 1000 × 1,3 = 0,0455 → 0,05 (không làm tròn lên 1đ)
		assertThat(Pricing.sellUnitPrice(d("35"), BigDecimal.ONE, d("30"))).isEqualByComparingTo("0.05").isLessThan(BigDecimal.ONE);
		assertThat(Pricing.sellUnitPrice(d("1000"), BigDecimal.ONE, d("30"))).isEqualByComparingTo("1.30");
		assertThat(Pricing.sellUnitPrice(d("120.5"), BigDecimal.ONE, d("30"))).isEqualByComparingTo("0.16"); // 0,15665
		assertThat(Pricing.sellUnitPrice(d("2500"), BigDecimal.ONE, d("30"))).isEqualByComparingTo("3.25");
	}

	@Test
	void ceilingBoundaries() {
		assertThat(Pricing.sellUnitPrice(d("45.1"), BigDecimal.ONE, d("0"))).isEqualByComparingTo("0.05"); // 0,0451
		assertThat(Pricing.sellUnitPrice(d("40"), BigDecimal.ONE, d("0"))).isEqualByComparingTo("0.04"); // 0,0400 đúng
		assertThat(Pricing.sellUnitPrice(d("40.000001"), BigDecimal.ONE, d("0"))).isEqualByComparingTo("0.05");
		assertThat(Pricing.sellUnitPrice(d("1"), BigDecimal.ONE, d("30"))).isEqualByComparingTo("0.01"); // 0,0013
		assertThat(Pricing.sellUnitPrice(d("0"), BigDecimal.ONE, d("30"))).isEqualByComparingTo("0.01");
		assertThat(Pricing.sellUnitPrice(d("35"), BigDecimal.ONE, d("30")).scale()).isEqualTo(2);
	}

	@Test
	void marginBounds() {
		assertThat(Pricing.sellUnitPrice(d("100"), BigDecimal.ONE, d("500"))).isEqualByComparingTo("0.60");
		assertThat(Pricing.sellUnitPrice(d("100"), BigDecimal.ONE, d("0"))).isEqualByComparingTo("0.10");
		assertThatThrownBy(() -> Pricing.sellUnitPrice(d("100"), BigDecimal.ONE, d("-0.1"))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> Pricing.sellUnitPrice(d("100"), BigDecimal.ONE, d("500.1"))).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void lowestIncludesTierPrices() {
		assertThat(Pricing.lowest(d("0.05"), List.of())).isEqualByComparingTo("0.05");
		assertThat(Pricing.lowest(d("0.05"), List.of(d("0.06"), d("0.04")))).isEqualByComparingTo("0.04");
		assertThat(Pricing.lowest(d("0.05"), List.of(d("0.05")))).isEqualByComparingTo("0.05");
	}

	@Test
	void marginPercentAgainstCost() {
		assertThat(Pricing.marginPercent(d("0.05"), d("0.035"))).isEqualByComparingTo("42.8");
		assertThat(Pricing.marginPercent(d("0.05"), d("0"))).isNull();
	}

	@Test
	void usdRateIsConvertedToVnd() {
		// Dịch vụ 1664 thật: 0,030468 USD / 1000, tỷ giá 26.520 → 808đ / 1000.
		assertThat(Pricing.costPerUnit(d("0.030468"), d("26520"))).isEqualByComparingTo("0.808011360");
		assertThat(Pricing.sellUnitPrice(d("0.030468"), d("26520"), d("30"))).isEqualByComparingTo("1.06");
		assertThat(Pricing.costPerUnit(d("0.000001"), d("26370.1234"))).isEqualByComparingTo("0.000026371"); // làm tròn LÊN
		assertThatThrownBy(() -> Pricing.costPerUnit(d("1"), d("0"))).isInstanceOf(IllegalArgumentException.class);
	}
}
