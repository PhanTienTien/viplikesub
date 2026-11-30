package com.viplikesub.order;

import java.math.BigDecimal;
import java.math.RoundingMode;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.viplikesub.common.Money;
import com.viplikesub.common.Times;
import com.viplikesub.wallet.TxType;
import com.viplikesub.wallet.WalletService;

/**
 * Hoàn tiền đơn. Gọi trong transaction đã KHOÁ dòng đơn. Mỗi đơn hoàn tối đa 1 lần: kiểm tra dưới khoá + ràng buộc UNIQUE
 * order_refunds.order_id trong DB.
 */
@Service
public class RefundService {

	private final OrderRefundRepository refunds;
	private final WalletService wallet;

	public RefundService(OrderRefundRepository refunds, WalletService wallet) {
		this.refunds = refunds;
		this.wallet = wallet;
	}

	/** Phần thiếu của đơn Partial: total × remains / quantity, làm tròn XUỐNG 0,01đ. */
	public static BigDecimal partialAmount(BigDecimal total, long remains, long quantity) {
		if (quantity <= 0 || remains < 0 || remains > quantity) {
			throw new IllegalArgumentException("remains phải trong [0, quantity]");
		}
		return total.multiply(BigDecimal.valueOf(remains))
				.divide(BigDecimal.valueOf(quantity), Money.AMOUNT_SCALE, RoundingMode.FLOOR);
	}

	/** @return true nếu đã hoàn ở lần gọi này, false nếu đơn đã được hoàn trước đó (không làm gì). */
	@Transactional(propagation = Propagation.MANDATORY)
	public boolean refund(Order lockedOrder, OrderRefund.Kind kind, BigDecimal amount, String reason, Long actorId) {
		if (refunds.existsByOrderId(lockedOrder.getId())) {
			return false;
		}
		BigDecimal a = Money.amount(amount);
		if (a.signum() < 0 || a.compareTo(lockedOrder.getTotal()) > 0) {
			throw new IllegalArgumentException("Số tiền hoàn phải trong [0, tổng tiền đơn]");
		}
		refunds.saveAndFlush(new OrderRefund(lockedOrder.getId(), a, kind, reason, actorId, Times.now()));
		if (a.signum() > 0) {
			wallet.apply(lockedOrder.getUserId(), TxType.REFUND, a,
					"Hoàn tiền đơn #" + lockedOrder.getId() + (kind == OrderRefund.Kind.PARTIAL ? " (một phần)" : ""),
					actorId, lockedOrder.getId(), null);
		}
		return true;
	}
}
