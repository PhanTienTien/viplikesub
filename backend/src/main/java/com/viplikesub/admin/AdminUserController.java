package com.viplikesub.admin;

import java.math.BigDecimal;

import org.springframework.data.domain.Sort;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.viplikesub.auth.AuthUser;
import com.viplikesub.common.Money;
import com.viplikesub.common.PageResponse;
import com.viplikesub.common.Times;
import com.viplikesub.user.Role;
import com.viplikesub.user.Tier;
import com.viplikesub.user.UserRow;
import com.viplikesub.wallet.dto.WalletDtos.TransactionResponse;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@RestController
@RequestMapping("/api/admin/users")
public class AdminUserController {

	private final AdminUserService service;

	public AdminUserController(AdminUserService service) {
		this.service = service;
	}

	public record UserResponse(Long id, String username, String email, Role role, Tier tier, boolean locked,
			String balance, String createdAt, boolean apiAllowed, String apiKeyHint) {
		static UserResponse of(UserRow r) {
			return new UserResponse(r.id(), r.username(), r.email(), r.role(), r.tier(), r.locked(),
					Money.str(r.balance()), Times.iso(r.createdAt()), r.apiAllowed(), r.apiKeyHint());
		}
	}

	public record ReasonRequest(
			@NotBlank(message = "Vui lòng nhập lý do") @Size(max = 500, message = "Lý do quá dài") String reason) {
	}

	public record AdjustRequest(@NotNull(message = "Chọn cộng hoặc trừ") AdminUserService.Direction direction,
			@NotNull(message = "Vui lòng nhập số tiền") BigDecimal amount,
			@NotBlank(message = "Vui lòng nhập lý do") @Size(max = 500, message = "Lý do quá dài") String reason) {
	}

	@GetMapping
	public PageResponse<UserResponse> list(@RequestParam(required = false) String q,
			@RequestParam(required = false) Boolean locked, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(service.search(q, locked,
				PageResponse.request(page, size, Sort.by(Sort.Direction.DESC, "id"))), UserResponse::of);
	}

	@PostMapping("/{id}/lock")
	public void lock(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
			@Valid @RequestBody ReasonRequest req) {
		service.setLocked(me.id(), id, true, req.reason());
	}

	@PostMapping("/{id}/unlock")
	public void unlock(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
			@Valid @RequestBody ReasonRequest req) {
		service.setLocked(me.id(), id, false, req.reason());
	}

	public record TierRequest(@NotNull(message = "Chọn cấp khách") Tier tier,
			@NotBlank(message = "Vui lòng nhập lý do") @Size(max = 500, message = "Lý do quá dài") String reason) {
	}

	@PutMapping("/{id}/tier")
	public void setTier(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
			@Valid @RequestBody TierRequest req) {
		service.setTier(me.id(), id, req.tier(), req.reason());
	}

	@PostMapping("/{id}/adjust")
	public TransactionResponse adjust(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
			@Valid @RequestBody AdjustRequest req) {
		return TransactionResponse.of(service.adjust(me.id(), id, req.direction(), req.amount(), req.reason()));
	}
}
