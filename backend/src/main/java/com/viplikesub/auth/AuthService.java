package com.viplikesub.auth;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.viplikesub.common.ApiException;
import com.viplikesub.common.Times;
import com.viplikesub.user.Role;
import com.viplikesub.user.User;
import com.viplikesub.user.UserRepository;
import com.viplikesub.wallet.WalletService;

@Service
public class AuthService {

	private static final String BAD_LOGIN = "Sai tên đăng nhập hoặc mật khẩu";

	private final UserRepository users;
	private final WalletService wallets;
	private final PasswordEncoder encoder;
	private final JwtService jwt;
	private final LoginHistoryService history;

	public AuthService(UserRepository users, WalletService wallets, PasswordEncoder encoder, JwtService jwt,
			LoginHistoryService history) {
		this.users = users;
		this.wallets = wallets;
		this.encoder = encoder;
		this.jwt = jwt;
		this.history = history;
	}

	public record Session(String token, User user) {
	}

	public static String normalize(String s) {
		return s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
	}

	@Transactional
	public Session register(String username, String email, String password, LoginHistoryService.Client client) {
		String u = normalize(username);
		String e = normalize(email);
		Map<String, String> taken = new LinkedHashMap<>();
		if (users.existsByUsername(u)) {
			taken.put("username", "Tên đăng nhập đã được sử dụng");
		}
		if (users.existsByEmail(e)) {
			taken.put("email", "Email đã được sử dụng");
		}
		if (!taken.isEmpty()) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "validation", "Dữ liệu không hợp lệ", taken);
		}
		User user = users.save(new User(u, e, encoder.encode(password), Role.CUSTOMER, Times.now()));
		wallets.createWallet(user.getId());
		history.record(user.getId(), LoginHistory.Kind.REGISTER, client);
		return new Session(jwt.issue(user), user);
	}

	/** Chỉ lần thành công được ghi lịch sử (sai mật khẩu / bị khoá thì không). */
	@Transactional
	public Session login(String identifier, String password, LoginHistoryService.Client client) {
		String id = normalize(identifier);
		User user = (id.contains("@") ? users.findByEmail(id) : users.findByUsername(id)).orElse(null);
		if (user == null || !encoder.matches(password, user.getPasswordHash())) {
			throw ApiException.unauthorized(BAD_LOGIN);
		}
		if (user.isLocked()) {
			throw ApiException.forbidden("account_locked", "Tài khoản đã bị khoá");
		}
		history.record(user.getId(), LoginHistory.Kind.LOGIN, client);
		return new Session(jwt.issue(user), user);
	}

	@Transactional
	public Session changePassword(Long userId, String currentPassword, String newPassword) {
		User user = users.findById(userId).orElseThrow(() -> ApiException.unauthorized("Phiên đăng nhập không hợp lệ"));
		if (!encoder.matches(currentPassword, user.getPasswordHash())) {
			throw ApiException.field("currentPassword", "Mật khẩu hiện tại không đúng");
		}
		user.setPasswordHash(encoder.encode(newPassword));
		user.bumpTokenVersion();
		users.flush();
		return new Session(jwt.issue(user), user);
	}
}
