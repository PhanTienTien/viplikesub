package com.viplikesub.admin;

import java.math.BigDecimal;
import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.viplikesub.alert.TelegramSender;
import com.viplikesub.audit.AuditService;
import com.viplikesub.auth.AuthUser;
import com.viplikesub.common.ApiException;
import com.viplikesub.common.Times;
import com.viplikesub.settings.SettingsService;
import com.viplikesub.settings.SettingsService.BankInfo;
import com.viplikesub.settings.SiteImageService;
import com.viplikesub.settings.SiteSettingsService;
import com.viplikesub.settings.SiteSettingsService.AdminSettings;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@RestController
@RequestMapping("/api/admin/settings")
public class AdminSettingsController {

	private final SettingsService settings;
	private final SiteSettingsService site;
	private final TelegramSender telegram;
	private final AuditService audit;
	private final SiteImageService images;

	public AdminSettingsController(SettingsService settings, SiteSettingsService site, TelegramSender telegram,
			AuditService audit, SiteImageService images) {
		this.images = images;
		this.settings = settings;
		this.site = site;
		this.telegram = telegram;
		this.audit = audit;
	}

	public record BankRequest(
			@NotBlank(message = "Vui lòng nhập tên ngân hàng") @Size(max = 100, message = "Quá dài") String bankName,
			@NotBlank(message = "Vui lòng nhập số tài khoản") @Size(max = 50, message = "Quá dài") String accountNumber,
			@NotBlank(message = "Vui lòng nhập chủ tài khoản") @Size(max = 100, message = "Quá dài") String accountName,
			@Size(max = SettingsService.TOPUP_NOTICE_MAX, message = "Lưu ý tối đa 500 ký tự") String notice) {
	}

	/** Thông tin ngân hàng + lưu ý; qrVersion: lúc cập nhật ảnh QR, null khi chưa có ảnh. */
	public record BankResponse(String bankName, String accountNumber, String accountName, String notice,
			String qrVersion) {
	}

	public record QrResponse(String qrVersion) {
	}

	/** Không bao giờ trả token Telegram, chỉ cho biết đã cấu hình hay chưa. */
	public record SettingsResponse(AdminSettings settings, boolean telegramConfigured) {
	}

	public record SettingsRequest(String siteName, String contactPhone, String contactZalo, String contactEmail,
			String supportUrl, @NotNull(message = "Nhập ngưỡng cảnh báo") BigDecimal balanceWarnThreshold,
			@NotNull(message = "Nhập ngưỡng dừng") BigDecimal balanceStopThreshold,
			@NotNull(message = "Nhập số phút") Integer balanceMaxAgeMinutes,
			@NotNull(message = "Nhập mức nạp tối thiểu") BigDecimal topupMin,
			@NotNull(message = "Nhập mức nạp tối đa") BigDecimal topupMax,
			@NotNull(message = "Nhập % lãi mặc định") BigDecimal defaultMarginPercent,
			@NotNull(message = "Nhập số tiền mỗi gói yêu thích") BigDecimal favoriteAmountPerSlot,
			@NotNull(message = "Nhập số gói yêu thích miễn phí") Integer favoriteFreeSlots) {
	}

	@GetMapping
	public SettingsResponse get() {
		return new SettingsResponse(site.get(), telegram.configured());
	}

	@PutMapping
	public SettingsResponse update(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody SettingsRequest r) {
		AdminSettings s = site.update(me.id(), new AdminSettings(r.siteName(), r.contactPhone(), r.contactZalo(),
				r.contactEmail(), r.supportUrl(), r.balanceWarnThreshold(), r.balanceStopThreshold(),
				r.balanceMaxAgeMinutes(), r.topupMin(), r.topupMax(), r.defaultMarginPercent(), r.favoriteAmountPerSlot(),
				r.favoriteFreeSlots()));
		return new SettingsResponse(s, telegram.configured());
	}

	/** Gửi 1 tin thử (NGOÀI transaction). */
	@PostMapping("/telegram-test")
	public Map<String, Object> telegramTest(@AuthenticationPrincipal AuthUser me) {
		if (!telegram.configured()) {
			throw ApiException.badRequest("telegram_not_configured",
					"Chưa cấu hình TELEGRAM_BOT_TOKEN / TELEGRAM_CHAT_ID trên máy chủ");
		}
		TelegramSender.Result r = telegram.send("[" + site.publicSite().name() + "] Tin thử từ trang quản trị (" + me.username() + ")");
		return r.ok() ? Map.of("ok", true) : Map.of("ok", false, "error", r.error());
	}

	@GetMapping("/bank")
	public BankResponse bank() {
		return bankResponse(settings.bankInfo());
	}

	private BankResponse bankResponse(BankInfo b) {
		return new BankResponse(b.bankName(), b.accountNumber(), b.accountName(), b.notice(),
				images.updatedAt(SiteImageService.TOPUP_QR).map(Times::iso).orElse(null));
	}

	/** Tải lên / thay ảnh QR: thân request là nội dung file ảnh (PNG, JPEG, WebP; tối đa 1 MB). */
	@PutMapping(path = "/bank/qr", consumes = MediaType.ALL_VALUE)
	public QrResponse uploadQr(@AuthenticationPrincipal AuthUser me, @RequestBody(required = false) byte[] data) {
		return new QrResponse(Times.iso(images.put(SiteImageService.TOPUP_QR, data, me.id()).updatedAt()));
	}

	@DeleteMapping("/bank/qr")
	public QrResponse deleteQr(@AuthenticationPrincipal AuthUser me) {
		if (!images.delete(SiteImageService.TOPUP_QR, me.id())) {
			throw ApiException.notFound("Chưa có ảnh QR");
		}
		return new QrResponse(null);
	}

	@PutMapping("/bank")
	@Transactional
	public BankResponse updateBank(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody BankRequest req) {
		BankInfo before = settings.bankInfo();
		settings.set(SettingsService.BANK_NAME, req.bankName().trim());
		settings.set(SettingsService.BANK_ACCOUNT_NUMBER, req.accountNumber().trim());
		settings.set(SettingsService.BANK_ACCOUNT_NAME, req.accountName().trim());
		settings.set(SettingsService.TOPUP_NOTICE, req.notice() == null ? "" : req.notice().trim());
		BankInfo after = settings.bankInfo();
		audit.record(me.id(), "SETTINGS_BANK", "settings", "bank", null, "before=" + before + ";after=" + after);
		return bankResponse(after);
	}
}
