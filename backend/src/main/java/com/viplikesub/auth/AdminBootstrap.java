package com.viplikesub.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.viplikesub.common.Times;
import com.viplikesub.user.Role;
import com.viplikesub.user.User;
import com.viplikesub.user.UserRepository;
import com.viplikesub.wallet.WalletService;

/**
 * Tạo admin đầu tiên từ biến môi trường ADMIN_BOOTSTRAP_* — CHỈ khi DB chưa có admin nào. Không bao giờ ghi đè hay
 * nâng quyền tài khoản có sẵn. Không có tài khoản mẫu nào trong migration.
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);
	static final int MIN_PASSWORD = 8;

	private final UserRepository users;
	private final WalletService wallets;
	private final PasswordEncoder encoder;
	private final String username;
	private final String email;
	private final String password;
	private final ObjectProvider<AdminBootstrap> self;

	public AdminBootstrap(UserRepository users, WalletService wallets, PasswordEncoder encoder,
			@Value("${app.admin-bootstrap.username:}") String username,
			@Value("${app.admin-bootstrap.email:}") String email,
			@Value("${app.admin-bootstrap.password:}") String password, ObjectProvider<AdminBootstrap> self) {
		this.users = users;
		this.wallets = wallets;
		this.encoder = encoder;
		this.username = username;
		this.email = email;
		this.password = password;
		this.self = self;
	}

	@Override
	public void run(ApplicationArguments args) {
		// Gọi qua proxy để có transaction (gọi thẳng this.bootstrap sẽ bỏ qua @Transactional).
		self.getObject().bootstrap(username, email, password);
	}

	public enum Result {
		CREATED, ADMIN_EXISTS, NOT_CONFIGURED, CONFLICT
	}

	@Transactional
	public Result bootstrap(String rawUsername, String rawEmail, String rawPassword) {
		if (users.existsByRole(Role.ADMIN)) {
			return Result.ADMIN_EXISTS;
		}
		String u = AuthService.normalize(rawUsername);
		String e = AuthService.normalize(rawEmail);
		if (u.isEmpty() || e.isEmpty() || rawPassword == null || rawPassword.length() < MIN_PASSWORD) {
			log.warn("Chưa có admin và thiếu / sai ADMIN_BOOTSTRAP_USERNAME, _EMAIL, _PASSWORD (mật khẩu >= {} ký tự)",
					MIN_PASSWORD);
			return Result.NOT_CONFIGURED;
		}
		if (users.existsByUsername(u) || users.existsByEmail(e)) {
			log.error("Không tạo admin đầu tiên: tên đăng nhập hoặc email đã thuộc tài khoản khác");
			return Result.CONFLICT;
		}
		User admin = users.save(new User(u, e, encoder.encode(rawPassword), Role.ADMIN, Times.now()));
		wallets.createWallet(admin.getId());
		log.info("Đã tạo admin đầu tiên: {}", u);
		return Result.CREATED;
	}
}
