package com.viplikesub.admin;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.viplikesub.audit.AuditService;
import com.viplikesub.auth.AuthUser;
import com.viplikesub.settings.SettingsService;
import com.viplikesub.settings.SettingsService.BankInfo;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** CP1: chỉ thông tin ngân hàng để nạp tiền dùng được. Cài đặt đầy đủ ở CP5. */
@RestController
@RequestMapping("/api/admin/settings")
public class AdminSettingsController {

	private final SettingsService settings;
	private final AuditService audit;

	public AdminSettingsController(SettingsService settings, AuditService audit) {
		this.settings = settings;
		this.audit = audit;
	}

	public record BankRequest(
			@NotBlank(message = "Vui lòng nhập tên ngân hàng") @Size(max = 100, message = "Quá dài") String bankName,
			@NotBlank(message = "Vui lòng nhập số tài khoản") @Size(max = 50, message = "Quá dài") String accountNumber,
			@NotBlank(message = "Vui lòng nhập chủ tài khoản") @Size(max = 100, message = "Quá dài") String accountName) {
	}

	@GetMapping("/bank")
	public BankInfo bank() {
		return settings.bankInfo();
	}

	@PutMapping("/bank")
	@Transactional
	public BankInfo updateBank(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody BankRequest req) {
		BankInfo before = settings.bankInfo();
		settings.set(SettingsService.BANK_NAME, req.bankName().trim());
		settings.set(SettingsService.BANK_ACCOUNT_NUMBER, req.accountNumber().trim());
		settings.set(SettingsService.BANK_ACCOUNT_NAME, req.accountName().trim());
		BankInfo after = settings.bankInfo();
		audit.record(me.id(), "SETTINGS_BANK", "settings", "bank", null, "before=" + before + ";after=" + after);
		return after;
	}
}
