package com.viplikesub.user;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.viplikesub.auth.AuthUser;
import com.viplikesub.common.ApiException;
import com.viplikesub.common.Times;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@RestController
@RequestMapping("/api/me")
public class ProfileController {

	private final UserRepository users;

	public ProfileController(UserRepository users) {
		this.users = users;
	}

	public record ProfileResponse(Long id, String username, String email, Role role, Tier tier, String createdAt) {
		static ProfileResponse of(User u) {
			return new ProfileResponse(u.getId(), u.getUsername(), u.getEmail(), u.getRole(), u.getTier(),
					Times.iso(u.getCreatedAt()));
		}
	}

	public record UpdateProfileRequest(
			@NotBlank(message = "Vui lòng nhập email") @Email(message = "Email không hợp lệ") @Size(max = 190, message = "Email quá dài") String email) {
	}

	@GetMapping
	public ProfileResponse me(@AuthenticationPrincipal AuthUser me) {
		return ProfileResponse.of(load(me));
	}

	@PutMapping
	@Transactional
	public ProfileResponse update(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody UpdateProfileRequest req) {
		User u = load(me);
		String email = req.email().trim().toLowerCase();
		if (!email.equals(u.getEmail()) && users.existsByEmail(email)) {
			throw ApiException.field("email", "Email đã được sử dụng");
		}
		u.setEmail(email);
		return ProfileResponse.of(u);
	}

	private User load(AuthUser me) {
		return users.findById(me.id()).orElseThrow(() -> ApiException.unauthorized("Phiên đăng nhập không hợp lệ"));
	}
}
