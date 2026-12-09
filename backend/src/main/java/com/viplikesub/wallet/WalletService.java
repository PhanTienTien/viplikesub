package com.viplikesub.wallet;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.viplikesub.common.ApiException;
import com.viplikesub.common.Money;
import com.viplikesub.common.Times;

/**
 * Cửa DUY NHẤT thay đổi số dư ví. Khoá dòng ví (FOR UPDATE), chặn số dư âm, ghi sổ cái trong cùng transaction.
 * Không bao giờ gọi mạng ở đây hoặc trong transaction gọi tới đây.
 */
@Service
public class WalletService {

	private final WalletRepository wallets;
	private final WalletTransactionRepository transactions;

	public WalletService(WalletRepository wallets, WalletTransactionRepository transactions) {
		this.wallets = wallets;
		this.transactions = transactions;
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void createWallet(Long userId) {
		wallets.save(new Wallet(userId, Money.amount(BigDecimal.ZERO), Times.now()));
	}

	/**
	 * Ghi một biến động ví.
	 *
	 * @param signedAmount dương cho loại cộng, âm cho loại trừ; tối đa 2 số lẻ
	 */
	@Transactional
	public WalletTransaction apply(Long userId, TxType type, BigDecimal signedAmount, String reason, Long actorId,
			Long orderId, Long topupId) {
		if (signedAmount == null || signedAmount.signum() == 0) {
			throw new IllegalArgumentException("Số tiền biến động phải khác 0");
		}
		if (type.isCredit() != (signedAmount.signum() > 0)) {
			throw new IllegalArgumentException("Dấu số tiền không khớp loại " + type);
		}
		if (!Money.hasAtMostScale(signedAmount, Money.AMOUNT_SCALE)) {
			throw new IllegalArgumentException("Số tiền có quá 2 số lẻ");
		}
		if (reason == null || reason.isBlank()) {
			throw new IllegalArgumentException("Thiếu lý do biến động");
		}

		Wallet wallet = wallets.lockByUserId(userId).orElseThrow(() -> ApiException.notFound("Không tìm thấy ví"));
		BigDecimal newBalance = wallet.getBalance().add(signedAmount);
		if (newBalance.signum() < 0) {
			throw ApiException.badRequest("insufficient_balance", "Số dư không đủ");
		}
		LocalDateTime now = Times.now();
		BigDecimal amount = Money.amount(signedAmount);
		wallet.setBalance(Money.amount(newBalance), now);
		return transactions.save(new WalletTransaction(userId, type, amount, wallet.getBalance(), orderId, topupId,
				reason.trim(), actorId, now));
	}

	@Transactional(readOnly = true)
	public BigDecimal balance(Long userId) {
		return wallets.findById(userId).map(Wallet::getBalance)
				.orElseThrow(() -> ApiException.notFound("Không tìm thấy ví"));
	}

	@Transactional(readOnly = true)
	public Page<WalletTransaction> history(Long userId, Pageable pageable) {
		return transactions.findByUserId(userId, pageable);
	}

	/** from / to: mốc UTC [from, to), null = không giới hạn. Mới nhất trước. */
	@Transactional(readOnly = true)
	public Page<WalletTransactionRepository.CashflowRow> cashflow(Long userId, TxType type, LocalDateTime from,
			LocalDateTime to, Pageable pageable) {
		return transactions.cashflow(userId, type, from, to, pageable);
	}

	@Transactional(readOnly = true)
	public WalletTransactionRepository.CashflowTotals cashflowTotals(Long userId, TxType type, LocalDateTime from,
			LocalDateTime to) {
		return transactions.cashflowTotals(userId, type, from, to);
	}
}
