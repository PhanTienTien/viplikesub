package com.viplikesub.wallet.dto;

import java.math.BigDecimal;

import com.viplikesub.common.Money;
import com.viplikesub.common.Times;
import com.viplikesub.wallet.TopupRequest;
import com.viplikesub.wallet.TopupRow;
import com.viplikesub.wallet.TopupStatus;
import com.viplikesub.wallet.TxType;
import com.viplikesub.wallet.WalletTransaction;

import jakarta.validation.constraints.NotNull;

/** DTO cho API ví. Tiền luôn trả dạng chuỗi scale 2. */
public final class WalletDtos {

	private WalletDtos() {
	}

	public record BalanceResponse(String balance) {
	}

	public record TransactionResponse(Long id, TxType type, String amount, String balanceAfter, String reason,
			Long orderId, Long topupId, String createdAt) {
		public static TransactionResponse of(WalletTransaction t) {
			return new TransactionResponse(t.getId(), t.getType(), Money.str(t.getAmount()),
					Money.str(t.getBalanceAfter()), t.getReason(), t.getOrderId(), t.getTopupId(),
					Times.iso(t.getCreatedAt()));
		}
	}

	public record CreateTopupRequest(@NotNull(message = "Vui lòng nhập số tiền") BigDecimal amount) {
	}

	public record TopupResponse(Long id, String code, String amount, TopupStatus status, String note,
			String createdAt, String reviewedAt) {
		public static TopupResponse of(TopupRequest t) {
			return new TopupResponse(t.getId(), t.getCode(), Money.str(t.getAmount()), t.getStatus(), t.getNote(),
					Times.iso(t.getCreatedAt()), Times.iso(t.getReviewedAt()));
		}
	}

	public record AdminTopupResponse(Long id, String code, String amount, TopupStatus status, String note,
			String createdAt, String reviewedAt, Long userId, String username) {
		public static AdminTopupResponse of(TopupRow r) {
			return new AdminTopupResponse(r.id(), r.code(), Money.str(r.amount()), r.status(), r.note(),
					Times.iso(r.createdAt()), Times.iso(r.reviewedAt()), r.userId(), r.username());
		}
	}

	public record TopupInfoResponse(String bankName, String accountNumber, String accountName, String min,
			String max) {
	}
}
