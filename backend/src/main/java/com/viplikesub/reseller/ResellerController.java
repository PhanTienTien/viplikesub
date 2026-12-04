package com.viplikesub.reseller;

import java.util.Map;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.viplikesub.auth.AuthUser;
import com.viplikesub.common.ApiException;
import com.viplikesub.user.User;

import jakarta.servlet.http.HttpServletRequest;

/** POST /api/v2 cho bên khác (xác thực bằng key) + quản lý key của chính khách. */
@RestController
public class ResellerController {

	private final ApiKeyService keys;
	private final ResellerService service;
	private final RateLimiter limiter;

	public ResellerController(ApiKeyService keys, ResellerService service, RateLimiter limiter) {
		this.keys = keys;
		this.service = service;
		this.limiter = limiter;
	}

	/** Lỗi nghiệp vụ = 200 + {"error"} (chuẩn SMM v2: bị từ chối rõ ràng). 429 = quá nhanh. 5xx = không rõ kết quả. */
	@PostMapping("/api/v2")
	public ResponseEntity<Object> call(@RequestParam Map<String, String> params, HttpServletRequest req) {
		if (req.getQueryString() != null) {
			// Key trên URL dễ lọt vào log.
			return ResponseEntity.badRequest().body(ResellerService.error("Send parameters in the POST body"));
		}
		if (!keys.enabled()) {
			return ResponseEntity.ok(ResellerService.error("API is disabled"));
		}
		Optional<User> user = keys.authenticate(params.get("key"));
		if (!limiter.allow(user.map(u -> "user:" + u.getId()).orElseGet(() -> "ip:" + req.getRemoteAddr()))) {
			return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
					.body(ResellerService.error("Too many requests"));
		}
		if (user.isEmpty()) {
			return ResponseEntity.ok(ResellerService.error("Invalid API key"));
		}
		try {
			return ResponseEntity.ok(service.handle(user.get(), params));
		} catch (ApiException e) {
			return ResponseEntity.ok(ResellerService.error(ResellerService.message(e)));
		}
	}

	@GetMapping("/api/me/api-key")
	public ApiKeyService.View view(@AuthenticationPrincipal AuthUser me) {
		return keys.view(me.id());
	}

	@PostMapping("/api/me/api-key")
	public Map<String, String> generate(@AuthenticationPrincipal AuthUser me) {
		return Map.of("key", keys.generate(me.id()));
	}

	@DeleteMapping("/api/me/api-key")
	public void revoke(@AuthenticationPrincipal AuthUser me) {
		keys.revoke(me.id());
	}
}
