package com.viplikesub.admin;

import org.springframework.data.domain.Sort;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.viplikesub.auth.AuthUser;
import com.viplikesub.common.PageResponse;
import com.viplikesub.wallet.TopupService;
import com.viplikesub.wallet.TopupStatus;
import com.viplikesub.wallet.dto.WalletDtos.AdminTopupResponse;
import com.viplikesub.wallet.dto.WalletDtos.TopupResponse;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@RestController
@RequestMapping("/api/admin/topups")
public class AdminTopupController {

	private final TopupService topups;

	public AdminTopupController(TopupService topups) {
		this.topups = topups;
	}

	public record ApproveRequest(@Size(max = 500, message = "Ghi chú quá dài") String note) {
	}

	public record RejectRequest(
			@NotBlank(message = "Vui lòng nhập lý do") @Size(max = 500, message = "Lý do quá dài") String reason) {
	}

	@GetMapping
	public PageResponse<AdminTopupResponse> list(@RequestParam(required = false) TopupStatus status,
			@RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(
				topups.search(status, q, PageResponse.request(page, size, Sort.by(Sort.Direction.DESC, "id"))),
				AdminTopupResponse::of);
	}

	@PostMapping("/{id}/approve")
	public TopupResponse approve(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
			@Valid @RequestBody(required = false) ApproveRequest req) {
		return TopupResponse.of(topups.approve(id, me.id(), req == null ? null : req.note()));
	}

	@PostMapping("/{id}/reject")
	public TopupResponse reject(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
			@Valid @RequestBody RejectRequest req) {
		return TopupResponse.of(topups.reject(id, me.id(), req.reason()));
	}
}
