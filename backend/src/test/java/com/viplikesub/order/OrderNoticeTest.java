package com.viplikesub.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

/** Định dạng tiền trong tin Telegram "đơn mới". */
class OrderNoticeTest {

	@Test
	void vndUsesVietnameseGroupingAndDropsZeroCents() {
		assertThat(OrderNotice.vnd(new BigDecimal("50.00"))).isEqualTo("50đ");
		assertThat(OrderNotice.vnd(new BigDecimal("1234567.50"))).isEqualTo("1.234.567,50đ");
		assertThat(OrderNotice.vnd(new BigDecimal("1000.05"))).isEqualTo("1.000,05đ");
		assertThat(OrderNotice.vnd(new BigDecimal("100000"))).isEqualTo("100.000đ");
		assertThat(OrderNotice.vnd(new BigDecimal("0.10"))).isEqualTo("0,10đ");
	}

	@Test
	void unitPriceKeepsAtLeastTwoDecimals() {
		assertThat(OrderNotice.unit(new BigDecimal("0.0500"))).isEqualTo("0,05đ");
		assertThat(OrderNotice.unit(new BigDecimal("0.0525"))).isEqualTo("0,0525đ");
		assertThat(OrderNotice.unit(new BigDecimal("1200"))).isEqualTo("1.200,00đ");
	}
}
