package com.viplikesub.wallet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.viplikesub.IntegrationTest;
import com.viplikesub.common.ApiException;

class WalletServiceTest extends IntegrationTest {

	@Autowired
	WalletService wallet;

	@Autowired
	WalletTransactionRepository transactions;

	private static BigDecimal d(String s) {
		return new BigDecimal(s);
	}

	@Test
	void creditAndDebitUpdateBalanceAndLedger() throws Exception {
		Long id = register().id();
		WalletTransaction t1 = wallet.apply(id, TxType.ADMIN_CREDIT, d("1000.50"), "cộng", null, null, null);
		WalletTransaction t2 = wallet.apply(id, TxType.ADMIN_DEBIT, d("-200.25"), "trừ", null, null, null);

		assertThat(t1.getBalanceAfter()).isEqualByComparingTo("1000.50");
		assertThat(t2.getBalanceAfter()).isEqualByComparingTo("800.25");
		assertThat(t2.getAmount()).isEqualByComparingTo("-200.25");
		assertThat(wallet.balance(id)).isEqualByComparingTo("800.25");
		assertThat(transactions.sumByUserId(id)).isEqualByComparingTo(wallet.balance(id));
		assertThat(transactions.countByUserId(id)).isEqualTo(2);
	}

	@Test
	void debitToExactlyZeroIsAllowed() throws Exception {
		Long id = register().id();
		wallet.apply(id, TxType.ADMIN_CREDIT, d("50"), "cộng", null, null, null);
		wallet.apply(id, TxType.ADMIN_DEBIT, d("-50"), "trừ hết", null, null, null);
		assertThat(wallet.balance(id)).isEqualByComparingTo("0");
	}

	@Test
	void debitBeyondBalanceIsRejectedAndChangesNothing() throws Exception {
		Long id = register().id();
		wallet.apply(id, TxType.ADMIN_CREDIT, d("100"), "cộng", null, null, null);

		assertThatThrownBy(() -> wallet.apply(id, TxType.ADMIN_DEBIT, d("-100.01"), "trừ", null, null, null))
				.isInstanceOf(ApiException.class)
				.hasMessage("Số dư không đủ");
		assertThat(wallet.balance(id)).isEqualByComparingTo("100");
		assertThat(transactions.countByUserId(id)).isEqualTo(1);
	}

	@Test
	void signMustMatchType() throws Exception {
		Long id = register().id();
		assertThatThrownBy(() -> wallet.apply(id, TxType.TOPUP, d("-10"), "x", null, null, null))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> wallet.apply(id, TxType.ADMIN_DEBIT, d("10"), "x", null, null, null))
				.isInstanceOf(IllegalArgumentException.class);
		assertThat(transactions.countByUserId(id)).isZero();
	}

	@Test
	void zeroNullTooManyDecimalsOrBlankReasonAreRejected() throws Exception {
		Long id = register().id();
		assertThatThrownBy(() -> wallet.apply(id, TxType.ADMIN_CREDIT, BigDecimal.ZERO, "x", null, null, null))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> wallet.apply(id, TxType.ADMIN_CREDIT, null, "x", null, null, null))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> wallet.apply(id, TxType.ADMIN_CREDIT, d("0.001"), "x", null, null, null))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> wallet.apply(id, TxType.ADMIN_CREDIT, d("1"), " ", null, null, null))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> wallet.apply(id, TxType.ADMIN_CREDIT, d("1"), null, null, null, null))
				.isInstanceOf(IllegalArgumentException.class);
		assertThat(transactions.countByUserId(id)).isZero();
		assertThat(wallet.balance(id)).isEqualByComparingTo("0");
	}

	@Test
	void ledgerKeepsReasonActorAndReferences() throws Exception {
		Long id = register().id();
		Long admin = adminId();
		WalletTransaction t = wallet.apply(id, TxType.ADMIN_CREDIT, d("5"), "  lý do  ", admin, null, null);
		assertThat(t.getReason()).isEqualTo("lý do");
		assertThat(t.getActorId()).isEqualTo(admin);
		assertThat(t.getType()).isEqualTo(TxType.ADMIN_CREDIT);
		assertThat(t.getUserId()).isEqualTo(id);
	}

	@Test
	void unknownWalletIs404() {
		assertThatThrownBy(() -> wallet.apply(999_999_999L, TxType.ADMIN_CREDIT, d("1"), "x", null, null, null))
				.isInstanceOf(ApiException.class);
		assertThatThrownBy(() -> wallet.balance(999_999_999L)).isInstanceOf(ApiException.class);
	}
}
