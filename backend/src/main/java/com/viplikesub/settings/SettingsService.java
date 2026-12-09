package com.viplikesub.settings;

import java.math.BigDecimal;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SettingsService {

	public static final String TOPUP_MIN = "topup.min";
	public static final String TOPUP_MAX = "topup.max";
	public static final String BANK_NAME = "bank.name";
	public static final String BANK_ACCOUNT_NUMBER = "bank.account_number";
	public static final String BANK_ACCOUNT_NAME = "bank.account_name";
	/** Lưu ý nạp tiền admin tự viết, khách thấy trên trang Ví. */
	public static final String TOPUP_NOTICE = "topup.notice";
	public static final int TOPUP_NOTICE_MAX = 500;

	private final SettingRepository repo;

	public SettingsService(SettingRepository repo) {
		this.repo = repo;
	}

	@Transactional(readOnly = true)
	public String get(String key) {
		return repo.findById(key).map(Setting::getValue).orElse("");
	}

	@Transactional(readOnly = true)
	public BigDecimal getDecimal(String key) {
		String v = get(key);
		if (v.isBlank()) {
			throw new IllegalStateException("Thiếu cài đặt " + key);
		}
		return new BigDecimal(v.trim());
	}

	@Transactional
	public void set(String key, String value) {
		repo.findById(key).ifPresentOrElse(s -> s.setValue(value), () -> repo.save(new Setting(key, value)));
	}

	public record BankInfo(String bankName, String accountNumber, String accountName, String notice) {
	}

	@Transactional(readOnly = true)
	public BankInfo bankInfo() {
		return new BankInfo(get(BANK_NAME), get(BANK_ACCOUNT_NUMBER), get(BANK_ACCOUNT_NAME), get(TOPUP_NOTICE));
	}
}
