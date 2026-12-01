package com.viplikesub.settings;

import java.math.BigDecimal;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.viplikesub.audit.AuditService;
import com.viplikesub.common.ApiException;

/** Cài đặt website do admin sửa. Ngân hàng có API riêng. Không chứa bí mật (token / key chỉ ở biến môi trường). */
@Service
public class SiteSettingsService {

	public static final String SITE_NAME = "site.name";
	public static final String CONTACT_PHONE = "site.contact_phone";
	public static final String CONTACT_ZALO = "site.contact_zalo";
	public static final String CONTACT_EMAIL = "site.contact_email";
	public static final String SUPPORT_URL = "site.support_url";
	public static final String DEFAULT_MARGIN = "catalog.default_margin";
	public static final String WARN = "balance.warn_threshold";
	public static final String STOP = "balance.stop_threshold";
	public static final String MAX_AGE = "balance.max_age_minutes";
	public static final String FAVORITE_AMOUNT_PER_SLOT = "favorites.amount_per_slot";
	public static final String FAVORITE_FREE_SLOTS = "favorites.free_slots";
	/** Trần tuyệt đối số gói yêu thích, bất kể số dư. */
	public static final int FAVORITE_HARD_CAP = 500;

	private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
	private static final Pattern PHONE = Pattern.compile("^[0-9+ .()-]{6,20}$");

	private final SettingsService settings;
	private final AuditService audit;

	public SiteSettingsService(SettingsService settings, AuditService audit) {
		this.settings = settings;
		this.audit = audit;
	}

	/** Thông tin công khai: tên website + liên hệ. Không có ngân hàng, ngưỡng hay gì nội bộ. */
	public record PublicSite(String name, String phone, String zalo, String email, String supportUrl) {
	}

	public record AdminSettings(String siteName, String contactPhone, String contactZalo, String contactEmail,
			String supportUrl, BigDecimal balanceWarnThreshold, BigDecimal balanceStopThreshold,
			int balanceMaxAgeMinutes, BigDecimal topupMin, BigDecimal topupMax, BigDecimal defaultMarginPercent,
			BigDecimal favoriteAmountPerSlot, int favoriteFreeSlots) {
	}

	/** Cách tính giới hạn yêu thích: free + làm_tròn_xuống(số dư / amountPerSlot), tối đa {@link #FAVORITE_HARD_CAP}. */
	public record FavoriteRule(BigDecimal amountPerSlot, int freeSlots) {
	}

	@Transactional(readOnly = true)
	public FavoriteRule favoriteRule() {
		return new FavoriteRule(settings.getDecimal(FAVORITE_AMOUNT_PER_SLOT),
				settings.getDecimal(FAVORITE_FREE_SLOTS).intValue());
	}

	@Transactional(readOnly = true)
	public PublicSite publicSite() {
		String name = settings.get(SITE_NAME);
		return new PublicSite(name.isBlank() ? "viplikesub" : name, settings.get(CONTACT_PHONE),
				settings.get(CONTACT_ZALO), settings.get(CONTACT_EMAIL), settings.get(SUPPORT_URL));
	}

	@Transactional(readOnly = true)
	public AdminSettings get() {
		return new AdminSettings(settings.get(SITE_NAME), settings.get(CONTACT_PHONE), settings.get(CONTACT_ZALO),
				settings.get(CONTACT_EMAIL), settings.get(SUPPORT_URL), settings.getDecimal(WARN),
				settings.getDecimal(STOP), settings.getDecimal(MAX_AGE).intValue(),
				settings.getDecimal(SettingsService.TOPUP_MIN), settings.getDecimal(SettingsService.TOPUP_MAX),
				settings.getDecimal(DEFAULT_MARGIN), settings.getDecimal(FAVORITE_AMOUNT_PER_SLOT),
				settings.getDecimal(FAVORITE_FREE_SLOTS).intValue());
	}

	@Transactional
	public AdminSettings update(Long adminId, AdminSettings s) {
		Map<String, String> errors = new LinkedHashMap<>();
		String name = trim(s.siteName());
		if (name.isEmpty() || name.length() > 60) {
			errors.put("siteName", "Tên website 1–60 ký tự");
		}
		String phone = trim(s.contactPhone());
		if (!phone.isEmpty() && !PHONE.matcher(phone).matches()) {
			errors.put("contactPhone", "Số điện thoại không hợp lệ");
		}
		String zalo = trim(s.contactZalo());
		if (zalo.length() > 100) {
			errors.put("contactZalo", "Tối đa 100 ký tự");
		}
		String email = trim(s.contactEmail());
		if (!email.isEmpty() && (!EMAIL.matcher(email).matches() || email.length() > 190)) {
			errors.put("contactEmail", "Email không hợp lệ");
		}
		String url = trim(s.supportUrl());
		if (!url.isEmpty() && !isHttpUrl(url)) {
			errors.put("supportUrl", "Link phải là địa chỉ http(s) hợp lệ");
		}
		BigDecimal warn = s.balanceWarnThreshold();
		BigDecimal stop = s.balanceStopThreshold();
		if (warn == null || warn.signum() < 0) {
			errors.put("balanceWarnThreshold", "Ngưỡng cảnh báo phải ≥ 0");
		}
		if (stop == null || stop.signum() < 0) {
			errors.put("balanceStopThreshold", "Ngưỡng dừng phải ≥ 0");
		} else if (warn != null && stop.compareTo(warn) > 0) {
			errors.put("balanceStopThreshold", "Ngưỡng dừng không được lớn hơn ngưỡng cảnh báo");
		}
		if (s.balanceMaxAgeMinutes() < 5 || s.balanceMaxAgeMinutes() > 1440) {
			errors.put("balanceMaxAgeMinutes", "Từ 5 đến 1440 phút");
		}
		BigDecimal min = s.topupMin();
		BigDecimal max = s.topupMax();
		if (min == null || min.signum() <= 0 || min.stripTrailingZeros().scale() > 0) {
			errors.put("topupMin", "Mức nạp tối thiểu là số nguyên > 0");
		}
		if (max == null || max.signum() <= 0 || max.stripTrailingZeros().scale() > 0) {
			errors.put("topupMax", "Mức nạp tối đa là số nguyên > 0");
		} else if (min != null && min.compareTo(max) > 0) {
			errors.put("topupMax", "Mức nạp tối đa phải ≥ tối thiểu");
		}
		BigDecimal margin = s.defaultMarginPercent();
		if (margin == null || margin.signum() < 0 || margin.compareTo(new BigDecimal("500")) > 0) {
			errors.put("defaultMarginPercent", "Lãi mặc định 0–500%");
		}
		BigDecimal perSlot = s.favoriteAmountPerSlot();
		if (perSlot == null || perSlot.signum() <= 0 || perSlot.stripTrailingZeros().scale() > 0
				|| perSlot.compareTo(new BigDecimal("1000000000")) > 0) {
			errors.put("favoriteAmountPerSlot", "Số tiền mỗi gói yêu thích là số nguyên từ 1đ đến 1.000.000.000đ");
		}
		if (s.favoriteFreeSlots() < 0 || s.favoriteFreeSlots() > FAVORITE_HARD_CAP) {
			errors.put("favoriteFreeSlots", "Số gói miễn phí từ 0 đến " + FAVORITE_HARD_CAP);
		}
		if (!errors.isEmpty()) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "validation", "Dữ liệu không hợp lệ", errors);
		}

		AdminSettings before = get();
		settings.set(SITE_NAME, name);
		settings.set(CONTACT_PHONE, phone);
		settings.set(CONTACT_ZALO, zalo);
		settings.set(CONTACT_EMAIL, email);
		settings.set(SUPPORT_URL, url);
		settings.set(WARN, warn.toPlainString());
		settings.set(STOP, stop.toPlainString());
		settings.set(MAX_AGE, String.valueOf(s.balanceMaxAgeMinutes()));
		settings.set(SettingsService.TOPUP_MIN, min.stripTrailingZeros().toPlainString());
		settings.set(SettingsService.TOPUP_MAX, max.stripTrailingZeros().toPlainString());
		settings.set(DEFAULT_MARGIN, margin.stripTrailingZeros().toPlainString());
		settings.set(FAVORITE_AMOUNT_PER_SLOT, perSlot.stripTrailingZeros().toPlainString());
		settings.set(FAVORITE_FREE_SLOTS, String.valueOf(s.favoriteFreeSlots()));
		AdminSettings after = get();
		audit.record(adminId, "SETTINGS_SITE", "settings", "site", null, "before=" + before + ";after=" + after);
		return after;
	}

	@Transactional(readOnly = true)
	public BigDecimal defaultMargin() {
		return settings.getDecimal(DEFAULT_MARGIN);
	}

	private static String trim(String s) {
		return s == null ? "" : s.trim();
	}

	private static boolean isHttpUrl(String s) {
		try {
			URI u = new URI(s);
			return ("http".equalsIgnoreCase(u.getScheme()) || "https".equalsIgnoreCase(u.getScheme()))
					&& u.getHost() != null && s.length() <= 300 && s.chars().noneMatch(Character::isWhitespace);
		} catch (Exception e) {
			return false;
		}
	}
}
