package com.viplikesub.wallet;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Locale;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.viplikesub.audit.AuditService;
import com.viplikesub.common.ApiException;
import com.viplikesub.common.Money;
import com.viplikesub.common.Times;
import com.viplikesub.settings.SettingsService;
import com.viplikesub.user.UserRepository;

/** Nạp tiền bằng chuyển khoản, admin đối chiếu sao kê rồi duyệt tay. */
@Service
public class TopupService {

	private static final int MAX_CODE_ATTEMPTS = 10;

	private final TopupRequestRepository topups;
	private final WalletService walletService;
	private final SettingsService settings;
	private final AuditService audit;
	private final TopupCodeGenerator codes;
	private final UserRepository users;

	public TopupService(TopupRequestRepository topups, WalletService walletService, SettingsService settings,
			AuditService audit, TopupCodeGenerator codes, UserRepository users) {
		this.users = users;
		this.topups = topups;
		this.walletService = walletService;
		this.settings = settings;
		this.audit = audit;
		this.codes = codes;
	}

	/** Tên tài khoản chuyển / ngân hàng chuyển: tối đa 100 ký tự (khớp cột DB). */
	public static final int SENDER_MAX = 100;

	/**
	 * Tạo yêu cầu nạp. Bắt buộc tên tài khoản chuyển để admin đối chiếu sao kê; ngân hàng chuyển tuỳ chọn.
	 * {@code remember}: lưu tên + ngân hàng vào hồ sơ để lần sau tự điền.
	 */
	@Transactional
	public TopupRequest create(Long userId, BigDecimal amount, String senderName, String senderBank,
			boolean remember) {
		if (amount == null) {
			throw ApiException.field("amount", "Vui lòng nhập số tiền");
		}
		if (!Money.hasAtMostScale(amount, 0)) {
			throw ApiException.field("amount", "Số tiền nạp phải là số nguyên");
		}
		BigDecimal min = settings.getDecimal(SettingsService.TOPUP_MIN);
		BigDecimal max = settings.getDecimal(SettingsService.TOPUP_MAX);
		if (amount.compareTo(min) < 0 || amount.compareTo(max) > 0) {
			throw ApiException.field("amount",
					"Số tiền nạp phải từ " + vnd(min) + " đến " + vnd(max));
		}
		String name = blankToNull(senderName);
		if (name == null) {
			throw ApiException.field("senderName", "Vui lòng nhập tên tài khoản chuyển tiền");
		}
		if (name.length() > SENDER_MAX) {
			throw ApiException.field("senderName", "Tên tài khoản chuyển tối đa " + SENDER_MAX + " ký tự");
		}
		String bank = blankToNull(senderBank);
		if (bank != null && bank.length() > SENDER_MAX) {
			throw ApiException.field("senderBank", "Tên ngân hàng tối đa " + SENDER_MAX + " ký tự");
		}
		if (remember) {
			users.findById(userId).orElseThrow(() -> ApiException.notFound("Không tìm thấy tài khoản"))
					.rememberTopupSender(name, bank);
		}
		return topups.save(new TopupRequest(userId, uniqueCode(), Money.amount(amount), name, bank, Times.now()));
	}

	@Transactional
	public TopupRequest approve(Long topupId, Long adminId, String note) {
		String cleanNote = blankToNull(note);
		int changed = topups.review(topupId, TopupStatus.APPROVED, adminId, Times.now(), cleanNote);
		TopupRequest t = topups.findById(topupId).orElseThrow(() -> ApiException.notFound("Không tìm thấy yêu cầu nạp"));
		if (changed != 1) {
			throw ApiException.conflict("topup_already_reviewed", "Yêu cầu nạp đã được xử lý trước đó");
		}
		walletService.apply(t.getUserId(), TxType.TOPUP, t.getAmount(), "Nạp tiền " + t.getCode(), adminId, null,
				t.getId());
		audit.record(adminId, "TOPUP_APPROVE", "topup", t.getId(), cleanNote, "amount=" + Money.str(t.getAmount()));
		return t;
	}

	@Transactional
	public TopupRequest reject(Long topupId, Long adminId, String reason) {
		String cleanReason = blankToNull(reason);
		if (cleanReason == null) {
			throw ApiException.field("reason", "Vui lòng nhập lý do");
		}
		int changed = topups.review(topupId, TopupStatus.REJECTED, adminId, Times.now(), cleanReason);
		TopupRequest t = topups.findById(topupId).orElseThrow(() -> ApiException.notFound("Không tìm thấy yêu cầu nạp"));
		if (changed != 1) {
			throw ApiException.conflict("topup_already_reviewed", "Yêu cầu nạp đã được xử lý trước đó");
		}
		audit.record(adminId, "TOPUP_REJECT", "topup", t.getId(), cleanReason, "amount=" + Money.str(t.getAmount()));
		return t;
	}

	/** Yêu cầu nạp của khách, lọc theo khoảng thời gian [from, to) giờ UTC (null = không giới hạn). */
	@Transactional(readOnly = true)
	public Page<TopupRequest> mine(Long userId, LocalDateTime from, LocalDateTime to, Pageable pageable) {
		return topups.findMine(userId, from, to, pageable);
	}

	/** Tổng tiền các yêu cầu nạp ĐÃ DUYỆT trong khoảng [from, to) (null = không giới hạn). */
	@Transactional(readOnly = true)
	public BigDecimal approvedTotal(Long userId, LocalDateTime from, LocalDateTime to) {
		BigDecimal v = topups.sumApproved(userId, from, to);
		return v == null ? BigDecimal.ZERO : v;
	}

	@Transactional(readOnly = true)
	public Page<TopupRow> search(TopupStatus status, String q, Pageable pageable) {
		String like = q == null || q.isBlank() ? null : "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
		return topups.search(status, like, pageable);
	}

	private String uniqueCode() {
		for (int i = 0; i < MAX_CODE_ATTEMPTS; i++) {
			String code = codes.next();
			if (!topups.existsByCode(code)) {
				return code;
			}
		}
		throw new IllegalStateException("Không sinh được mã nạp duy nhất");
	}

	private static String blankToNull(String s) {
		return s == null || s.isBlank() ? null : s.trim();
	}

	static String vnd(BigDecimal v) {
		return String.format(Locale.forLanguageTag("vi-VN"), "%,d", v.longValueExact()) + "đ";
	}
}
