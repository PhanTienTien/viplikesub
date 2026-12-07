package com.viplikesub.auth;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.viplikesub.user.Role;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@RestController
public class AuthController {

	private final AuthService auth;

	public AuthController(AuthService auth) {
		this.auth = auth;
	}

	public record RegisterRequest(
			@NotBlank(message = "Vui lòng nhập tên đăng nhập")
			@Pattern(regexp = "^[A-Za-z0-9_]{3,30}$", message = "Tên đăng nhập 3–30 ký tự, chỉ gồm chữ không dấu, số và dấu _")
			String username,
			@NotBlank(message = "Vui lòng nhập email") @Email(message = "Email không hợp lệ") @Size(max = 190, message = "Email quá dài")
			String email,
			@NotBlank(message = "Vui lòng nhập mật khẩu") @Size(min = 8, max = 72, message = "Mật khẩu từ 8 đến 72 ký tự")
			String password) {
	}

	public record LoginRequest(
			@NotBlank(message = "Vui lòng nhập tên đăng nhập hoặc email") String identifier,
			@NotBlank(message = "Vui lòng nhập mật khẩu") String password) {
	}

	public record ChangePasswordRequest(
			@NotBlank(message = "Vui lòng nhập mật khẩu hiện tại") String currentPassword,
			@NotBlank(message = "Vui lòng nhập mật khẩu mới") @Size(min = 8, max = 72, message = "Mật khẩu từ 8 đến 72 ký tự")
			String newPassword) {
	}

	public record SessionResponse(String token, Long userId, String username, Role role) {
		static SessionResponse of(AuthService.Session s) {
			return new SessionResponse(s.token(), s.user().getId(), s.user().getUsername(), s.user().getRole());
		}
	}

	@PostMapping("/api/auth/register")
	@ResponseStatus(HttpStatus.CREATED)
	public SessionResponse register(@Valid @RequestBody RegisterRequest req, HttpServletRequest http) {
		return SessionResponse.of(
				auth.register(req.username(), req.email(), req.password(), LoginHistoryService.Client.of(http)));
	}

	@PostMapping("/api/auth/login")
	public SessionResponse login(@Valid @RequestBody LoginRequest req, HttpServletRequest http) {
		return SessionResponse.of(auth.login(req.identifier(), req.password(), LoginHistoryService.Client.of(http)));
	}

	@PostMapping("/api/me/password")
	public SessionResponse changePassword(@AuthenticationPrincipal AuthUser me,
			@Valid @RequestBody ChangePasswordRequest req) {
		return SessionResponse.of(auth.changePassword(me.id(), req.currentPassword(), req.newPassword()));
	}
}
