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

	/** remember: lưu tên + ngân hàng chuyển cho lần sau (mặc định có). */
	public record CreateTopupRequest(@NotNull(message = "Vui lòng nhập số tiền") BigDecimal amount, String senderName,
			String senderBank, Boolean remember) {
	}

	public record TopupResponse(Long id, String code, String amount, TopupStatus status, String note,
			String createdAt, String reviewedAt, String senderName, String senderBank) {
		public static TopupResponse of(TopupRequest t) {
			return new TopupResponse(t.getId(), t.getCode(), Money.str(t.getAmount()), t.getStatus(), t.getNote(),
					Times.iso(t.getCreatedAt()), Times.iso(t.getReviewedAt()), t.getSenderName(), t.getSenderBank());
		}
	}

	public record AdminTopupResponse(Long id, String code, String amount, TopupStatus status, String note,
			String createdAt, String reviewedAt, Long userId, String username, String senderName, String senderBank) {
		public static AdminTopupResponse of(TopupRow r) {
			return new AdminTopupResponse(r.id(), r.code(), Money.str(r.amount()), r.status(), r.note(),
					Times.iso(r.createdAt()), Times.iso(r.reviewedAt()), r.userId(), r.username(), r.senderName(),
					r.senderBank());
		}
	}

	/**
	 * Thông tin chuyển khoản cho khách. qrVersion: thời điểm ảnh QR được cập nhật (dùng làm tham số chống cache), null
	 * khi admin chưa tải ảnh. notice: lưu ý nạp tiền admin tự viết.
	 */
	public record TopupInfoResponse(String bankName, String accountNumber, String accountName, String min,
			String max, String qrVersion, String notice) {
	}

	/** Đầu trang Ví: hạng, tổng đã nạp (yêu cầu nạp đã duyệt), tên / ngân hàng chuyển đã lưu. */
	public record WalletSummaryResponse(String tier, String totalTopup, String senderName, String senderBank) {
	}

	/** Tổng tiền các yêu cầu nạp đã duyệt trong khoảng ngày đang lọc. */
	public record TopupTotalResponse(String approvedTotal) {
	}

	/** 1 dòng trang Dòng tiền. productName / packageName / quantity chỉ có với dòng gắn đơn. */
	public record CashflowItem(Long id, TxType type, String amount, String balanceAfter, String reason, Long orderId,
			String productName, String packageName, Long quantity, String createdAt) {
		public static CashflowItem of(com.viplikesub.wallet.WalletTransactionRepository.CashflowRow r) {
			WalletTransaction t = r.tx();
			return new CashflowItem(t.getId(), t.getType(), Money.str(t.getAmount()), Money.str(t.getBalanceAfter()),
					t.getReason(), t.getOrderId(), r.productName(), r.packageName(), r.quantity(),
					Times.iso(t.getCreatedAt()));
		}
	}

	/** credit: tổng tiền vào (dương); debit: tổng tiền ra (âm hoặc 0). */
	public record CashflowTotalResponse(String credit, String debit) {
	}
}
