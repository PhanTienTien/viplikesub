package com.viplikesub.admin;

import java.util.Map;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.viplikesub.auth.AuthUser;
import com.viplikesub.reseller.ApiKeyService;

/** Bật / tắt API bán lại, cấp quyền và thu hồi key của khách. Mọi thao tác có lý do + lịch sử. */
@RestController
@RequestMapping("/api/admin/reseller")
public class AdminResellerController {

	private final ApiKeyService keys;

	public AdminResellerController(ApiKeyService keys) {
		this.keys = keys;
	}

	public record ToggleRequest(boolean value, String reason) {
	}

	public record ReasonRequest(String reason) {
	}

	@GetMapping
	public Map<String, Boolean> get() {
		return Map.of("enabled", keys.enabled());
	}

	@PutMapping
	public Map<String, Boolean> set(@AuthenticationPrincipal AuthUser me, @RequestBody ToggleRequest r) {
		keys.setEnabled(me.id(), r.value(), r.reason());
		return get();
	}

	@PutMapping("/users/{id}/access")
	public void access(@AuthenticationPrincipal AuthUser me, @PathVariable Long id, @RequestBody ToggleRequest r) {
		keys.setAllowed(me.id(), id, r.value(), r.reason());
	}

	@PostMapping("/users/{id}/revoke-key")
	public void revoke(@AuthenticationPrincipal AuthUser me, @PathVariable Long id, @RequestBody ReasonRequest r) {
		keys.revokeByAdmin(me.id(), id, r.reason());
	}
}
