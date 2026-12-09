package com.viplikesub.wallet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

import com.viplikesub.OrderIntegrationTest;
import com.viplikesub.common.Money;
import com.viplikesub.order.Order;

/** Trang Dòng tiền: mọi biến động ví của chính khách, kèm thông tin đơn, lọc ngày (giờ VN) / loại, tổng vào / ra. */
class CashflowApiTest extends OrderIntegrationTest {

	private WalletTransaction last(Long userId, TxType type) {
		return ledger.findAll().stream().filter(t -> t.getUserId().equals(userId) && t.getType() == type)
				.reduce((x, y) -> y).orElseThrow();
	}

	@Test
	void listsAllMovementsNewestFirstWithOrderDetailAndTotals() throws Exception {
		Ready r = ready("100000");
		Order o = place(r, link(), 1000);
		BigDecimal debit = last(r.customer().id(), TxType.ORDER_DEBIT).getAmount();
		wallet.apply(r.customer().id(), TxType.REFUND, new BigDecimal("1234.56"),
				"Hoàn tiền đơn #" + o.getId() + " (một phần)", null, o.getId(), null);

		Ready other = ready("777");
		String token = r.customer().token();

		mvc.perform(auth(get("/api/me/cashflow"), token)).andExpect(status().isOk())
				.andExpect(jsonPath("$.total").value(3))
				.andExpect(jsonPath("$.items[0].type").value("REFUND"))
				.andExpect(jsonPath("$.items[0].amount").value("1234.56"))
				.andExpect(jsonPath("$.items[0].orderId").value(o.getId()))
				.andExpect(jsonPath("$.items[0].productName").value(o.getProductName()))
				.andExpect(jsonPath("$.items[0].packageName").value(o.getPackageName()))
				.andExpect(jsonPath("$.items[0].quantity").value(1000))
				.andExpect(jsonPath("$.items[1].type").value("ORDER_DEBIT"))
				.andExpect(jsonPath("$.items[1].amount").value(Money.str(debit)))
				.andExpect(jsonPath("$.items[1].reason").value("Đặt đơn #" + o.getId()))
				.andExpect(jsonPath("$.items[1].quantity").value(1000))
				.andExpect(jsonPath("$.items[2].type").value("ADMIN_CREDIT"))
				.andExpect(jsonPath("$.items[2].balanceAfter").value("100000.00"))
				.andExpect(jsonPath("$.items[2].orderId").doesNotExist())
				.andExpect(jsonPath("$.items[2].productName").doesNotExist())
				.andExpect(jsonPath("$.items[0].balanceAfter").value(Money.str(balance(r.customer()))));

		mvc.perform(auth(get("/api/me/cashflow/total"), token)).andExpect(status().isOk())
				.andExpect(jsonPath("$.credit").value("101234.56"))
				.andExpect(jsonPath("$.debit").value(Money.str(debit)));

		mvc.perform(auth(get("/api/me/cashflow").param("type", "ORDER_DEBIT"), token))
				.andExpect(jsonPath("$.total").value(1))
				.andExpect(jsonPath("$.items[0].type").value("ORDER_DEBIT"));
		mvc.perform(auth(get("/api/me/cashflow/total").param("type", "REFUND"), token))
				.andExpect(jsonPath("$.credit").value("1234.56"))
				.andExpect(jsonPath("$.debit").value("0.00"));

		// Khách khác chỉ thấy của mình; chưa đăng nhập bị chặn.
		mvc.perform(auth(get("/api/me/cashflow"), other.customer().token()))
				.andExpect(jsonPath("$.total").value(1))
				.andExpect(jsonPath("$.items[0].amount").value("777.00"));
		mvc.perform(auth(get("/api/me/cashflow/total"), other.customer().token()))
				.andExpect(jsonPath("$.credit").value("777.00"))
				.andExpect(jsonPath("$.debit").value("0.00"));
		mvc.perform(get("/api/me/cashflow")).andExpect(status().isUnauthorized());
		// Mở đơn của người khác qua trang Đơn hàng: không thấy.
		mvc.perform(auth(get("/api/orders/" + o.getId()), other.customer().token())).andExpect(status().isNotFound());
		mvc.perform(auth(get("/api/orders/" + o.getId()), token)).andExpect(status().isOk());
	}

	@Test
	void dateFilterUsesVietnamDaysInclusiveAndRejectsBadInput() throws Exception {
		Ready r = ready("0");
		Long id = r.customer().id();
		String token = r.customer().token();
		WalletTransaction a = wallet.apply(id, TxType.ADMIN_CREDIT, new BigDecimal("100"), "a", null, null, null);
		WalletTransaction b = wallet.apply(id, TxType.ADMIN_CREDIT, new BigDecimal("200"), "b", null, null, null);
		WalletTransaction c = wallet.apply(id, TxType.ADMIN_DEBIT, new BigDecimal("-50"), "c", null, null, null);
		// 23:59:59 ngày 1/1 giờ VN, 00:00 ngày 2/1 giờ VN, 00:00 ngày 3/1 giờ VN (lưu UTC).
		jdbc.update("update wallet_transactions set created_at = ? where id = ?", LocalDateTime.of(2026, 1, 1, 16, 59, 59), a.getId());
		jdbc.update("update wallet_transactions set created_at = ? where id = ?", LocalDateTime.of(2026, 1, 1, 17, 0), b.getId());
		jdbc.update("update wallet_transactions set created_at = ? where id = ?", LocalDateTime.of(2026, 1, 2, 17, 0), c.getId());

		mvc.perform(auth(get("/api/me/cashflow").param("from", "2026-01-01").param("to", "2026-01-01"), token))
				.andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].reason").value("a"));
		mvc.perform(auth(get("/api/me/cashflow").param("from", "2026-01-02"), token))
				.andExpect(jsonPath("$.total").value(2)).andExpect(jsonPath("$.items[0].reason").value("c"));
		mvc.perform(auth(get("/api/me/cashflow").param("to", "2026-01-02"), token))
				.andExpect(jsonPath("$.total").value(2)).andExpect(jsonPath("$.items[0].reason").value("b"));
		mvc.perform(auth(get("/api/me/cashflow/total").param("from", "2026-01-02").param("to", "2026-01-03"), token))
				.andExpect(jsonPath("$.credit").value("200.00")).andExpect(jsonPath("$.debit").value("-50.00"));
		mvc.perform(auth(get("/api/me/cashflow/total").param("from", "2027-01-01"), token))
				.andExpect(jsonPath("$.credit").value("0.00")).andExpect(jsonPath("$.debit").value("0.00"));

		mvc.perform(auth(get("/api/me/cashflow").param("from", "2026-01-03").param("to", "2026-01-02"), token))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fields.from").value("Ngày bắt đầu phải trước ngày kết thúc"));
		mvc.perform(auth(get("/api/me/cashflow/total").param("from", "2026-01-03").param("to", "2026-01-02"), token))
				.andExpect(status().isBadRequest());
		mvc.perform(auth(get("/api/me/cashflow").param("type", "KHONG_CO"), token)).andExpect(status().isBadRequest());
		mvc.perform(auth(get("/api/me/cashflow").param("from", "01/01/2026"), token)).andExpect(status().isBadRequest());
		assertThat(c.getAmount()).isNegative();
	}
}
