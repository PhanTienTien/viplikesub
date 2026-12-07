package com.viplikesub.auth;

import org.springframework.data.domain.Sort;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.viplikesub.common.PageResponse;
import com.viplikesub.common.Times;

/** Lịch sử đăng nhập: khách xem của mình, admin xem của mọi tài khoản (đường dẫn /api/admin/** chỉ cho ADMIN). */
@RestController
public class LoginHistoryController {

	private final LoginHistoryRepository repo;

	public LoginHistoryController(LoginHistoryRepository repo) {
		this.repo = repo;
	}

	/** Khách không cần chuỗi User-Agent đầy đủ, chỉ mô tả thiết bị. */
	public record MyLogin(Long id, LoginHistory.Kind kind, String ip, String device, String createdAt) {
	}

	public record AdminLogin(Long id, Long userId, String username, LoginHistory.Kind kind, String ip, String device,
			String userAgent, String createdAt) {
	}

	@GetMapping("/api/me/logins")
	@Transactional(readOnly = true)
	public PageResponse<MyLogin> mine(@AuthenticationPrincipal AuthUser me, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(repo.findByUserId(me.id(), PageResponse.request(page, size, Sort.by(Sort.Direction.DESC, "id"))),
				h -> new MyLogin(h.getId(), h.getKind(), h.getIp(), h.getDevice(), Times.iso(h.getCreatedAt())));
	}

	@GetMapping("/api/admin/logins")
	@Transactional(readOnly = true)
	public PageResponse<AdminLogin> all(@RequestParam(required = false) String q,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "30") int size) {
		String filter = q == null ? "" : q.strip().toLowerCase(java.util.Locale.ROOT);
		return PageResponse.of(repo.search(filter, PageResponse.request(page, size, Sort.unsorted())), r -> {
			LoginHistory h = r.entry();
			return new AdminLogin(h.getId(), h.getUserId(), r.username(), h.getKind(), h.getIp(), h.getDevice(),
					h.getUserAgent(), Times.iso(h.getCreatedAt()));
		});
	}
}
