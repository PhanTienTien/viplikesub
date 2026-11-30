package com.viplikesub.wallet;

/** Loại biến động ví. Dấu của số tiền được ràng buộc theo loại. */
public enum TxType {
	TOPUP(true), ORDER_DEBIT(false), REFUND(true), ADMIN_CREDIT(true), ADMIN_DEBIT(false);

	private final boolean credit;

	TxType(boolean credit) {
		this.credit = credit;
	}

	public boolean isCredit() {
		return credit;
	}
}
