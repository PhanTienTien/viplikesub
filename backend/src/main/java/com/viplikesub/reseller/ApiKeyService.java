package com.viplikesub.reseller;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.viplikesub.audit.AuditService;
import com.viplikesub.common.ApiException;
import com.viplikesub.common.Times;
import com.viplikesub.settings.SettingsService;
import com.viplikesub.user.Role;
import com.viplikesub.user.User;
import com.viplikesub.user.UserRepository;

/** Bật / tắt API, cấp quyền từng khách, tạo / thu hồi / xác thực key. */
@Service
public class ApiKeyService {

	public static final String ENABLED = "api.enabled";
	static final String PREFIX = "vls_";
	private static final SecureRandom RANDOM = new SecureRandom();

	private final ApiKeyRepository keys;
	private final UserRepository users;
	private final SettingsService settings;
	private final AuditService audit;

	public ApiKeyService(ApiKeyRepository keys, UserRepository users, SettingsService settings, AuditService audit) {
		this.keys = keys;
		this.users = users;
		this.settings = settings;
		this.audit = audit;
	}

	public static String sha256(String s) {
		try {
			return HexFormat.of().formatHex(
					MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	@Transactional(readOnly = true)
	public boolean enabled() {
		return "1".equals(settings.get(ENABLED));
	}

	@Transactional
	public void setEnabled(Long adminId, boolean enabled, String reason) {
		String r = requireReason(reason);
		if (enabled() == enabled) {
			throw ApiException.conflict("no_change", enabled ? "API đang bật" : "API đang tắt");
		}
		settings.set(ENABLED, enabled ? "1" : "0");
		audit.record(adminId, enabled ? "API_ENABLE" : "API_DISABLE", "settings", ENABLED, r, null);
	}

	/** Bỏ quyền thì xoá luôn key: cấp lại quyền không làm key cũ sống lại. */
	@Transactional
	public void setAllowed(Long adminId, Long userId, boolean allowed, String reason) {
		String r = requireReason(reason);
		User u = customer(userId);
		if (u.isApiAllowed() == allowed) {
			throw ApiException.conflict("no_change", allowed ? "Khách đã có quyền API" : "Khách chưa có quyền API");
		}
		u.setApiAllowed(allowed);
		if (!allowed) {
			keys.findByUserId(userId).ifPresent(keys::delete);
		}
		audit.record(adminId, allowed ? "API_ALLOW" : "API_DENY", "user", userId, r, null);
	}

	@Transactional
	public void revokeByAdmin(Long adminId, Long userId, String reason) {
		String r = requireReason(reason);
		customer(userId);
		ApiKey k = keys.findByUserId(userId)
				.orElseThrow(() -> ApiException.conflict("no_key", "Khách chưa có API key"));
		keys.delete(k);
		audit.record(adminId, "API_KEY_REVOKE", "user", userId, r, "hint=" + k.getHint());
	}

	public record View(boolean enabled, boolean allowed, String hint, String createdAt) {
	}

	@Transactional(readOnly = true)
	public View view(Long userId) {
		Optional<ApiKey> k = keys.findByUserId(userId);
		return new View(enabled(), users.findById(userId).map(User::isApiAllowed).orElse(false),
				k.map(ApiKey::getHint).orElse(null), k.map(x -> Times.iso(x.getCreatedAt())).orElse(null));
	}

	/** Tạo / thay key. Trả key gốc ĐÚNG MỘT LẦN. */
	@Transactional
	public String generate(Long userId) {
		if (!users.findById(userId).map(User::isApiAllowed).orElse(false)) {
			throw ApiException.forbidden("api_not_allowed", "Tài khoản chưa được cấp quyền API, vui lòng liên hệ hỗ trợ");
		}
		byte[] raw = new byte[32];
		RANDOM.nextBytes(raw);
		String key = PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
		ApiKey k = keys.findByUserId(userId).orElseGet(() -> new ApiKey(userId));
		k.replace(sha256(key), key.substring(key.length() - 4), Times.now());
		keys.saveAndFlush(k);
		return key;
	}

	@Transactional
	public void revoke(Long userId) {
		keys.findByUserId(userId).ifPresent(keys::delete);
	}

	/** Kiểm với DB ở mỗi lần gọi: khoá tài khoản / bỏ quyền / thu hồi có hiệu lực ngay. */
	@Transactional(readOnly = true)
	public Optional<User> authenticate(String key) {
		if (key == null || key.isBlank()) {
			return Optional.empty();
		}
		return keys.findByKeyHash(sha256(key.trim())).flatMap(k -> users.findById(k.getUserId()))
				.filter(u -> u.isApiAllowed() && !u.isLocked());
	}

	private User customer(Long userId) {
		return users.findById(userId).filter(u -> u.getRole() == Role.CUSTOMER)
				.orElseThrow(() -> ApiException.notFound("Không tìm thấy khách"));
	}

	private static String requireReason(String reason) {
		if (reason == null || reason.isBlank()) {
			throw ApiException.field("reason", "Vui lòng nhập lý do");
		}
		if (reason.trim().length() > 500) {
			throw ApiException.field("reason", "Lý do quá dài");
		}
		return reason.trim();
	}
}
