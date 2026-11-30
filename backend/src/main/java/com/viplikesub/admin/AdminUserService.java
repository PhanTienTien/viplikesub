package com.viplikesub.admin;

import java.math.BigDecimal;
import java.util.Locale;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.viplikesub.audit.AuditService;
import com.viplikesub.common.ApiException;
import com.viplikesub.common.Money;
import com.viplikesub.user.Tier;
import com.viplikesub.user.User;
import com.viplikesub.user.UserRepository;
import com.viplikesub.user.UserRow;
import com.viplikesub.wallet.TxType;
import com.viplikesub.wallet.WalletService;
import com.viplikesub.wallet.WalletTransaction;

@Service
public class AdminUserService {

	public enum Direction {
		CREDIT, DEBIT
	}

	private final UserRepository users;
	private final WalletService wallets;
	private final AuditService audit;

	public AdminUserService(UserRepository users, WalletService wallets, AuditService audit) {
		this.users = users;
		this.wallets = wallets;
		this.audit = audit;
	}

	@Transactional(readOnly = true)
	public Page<UserRow> search(String q, Boolean locked, Pageable pageable) {
		String like = q == null || q.isBlank() ? null : "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
		return users.search(like, locked, pageable);
	}

	@Transactional
	public void setLocked(Long adminId, Long userId, boolean locked, String reason) {
		String r = requireReason(reason);
		if (adminId.equals(userId)) {
			throw ApiException.badRequest("self_lock", "Không thể tự khoá / mở tài khoản của mình");
		}
		User u = users.findById(userId).orElseThrow(() -> ApiException.notFound("Không tìm thấy người dùng"));
		if (u.isLocked() == locked) {
			throw ApiException.conflict("no_change", locked ? "Tài khoản đã bị khoá" : "Tài khoản đang mở");
		}
		u.setLocked(locked);
		if (locked) {
			u.bumpTokenVersion();
		}
		audit.record(adminId, locked ? "USER_LOCK" : "USER_UNLOCK", "user", userId, r, null);
	}

	@Transactional
	public void setTier(Long adminId, Long userId, Tier tier, String reason) {
		String r = requireReason(reason);
		User u = users.findById(userId).orElseThrow(() -> ApiException.notFound("Không tìm thấy người dùng"));
		if (tier == null) {
			throw ApiException.field("tier", "Chọn cấp khách");
		}
		if (u.getTier() == tier) {
			throw ApiException.conflict("no_change", "Khách đã ở cấp này");
		}
		Tier from = u.getTier();
		u.setTier(tier);
		audit.record(adminId, "USER_TIER", "user", userId, r, "from=" + from + ";to=" + tier);
	}

	@Transactional
	public WalletTransaction adjust(Long adminId, Long userId, Direction direction, BigDecimal amount, String reason) {
		String r = requireReason(reason);
		if (amount == null || amount.signum() <= 0) {
			throw ApiException.field("amount", "Số tiền phải lớn hơn 0");
		}
		if (!Money.hasAtMostScale(amount, Money.AMOUNT_SCALE)) {
			throw ApiException.field("amount", "Số tiền tối đa 2 số lẻ");
		}
		if (!users.existsById(userId)) {
			throw ApiException.notFound("Không tìm thấy người dùng");
		}
		boolean credit = direction == Direction.CREDIT;
		WalletTransaction tx = wallets.apply(userId, credit ? TxType.ADMIN_CREDIT : TxType.ADMIN_DEBIT,
				credit ? amount : amount.negate(), r, adminId, null, null);
		audit.record(adminId, credit ? "WALLET_CREDIT" : "WALLET_DEBIT", "user", userId, r,
				"amount=" + Money.str(amount) + ";tx=" + tx.getId());
		return tx;
	}

	static String requireReason(String reason) {
		if (reason == null || reason.isBlank()) {
			throw ApiException.field("reason", "Vui lòng nhập lý do");
		}
		return reason.trim();
	}
}
