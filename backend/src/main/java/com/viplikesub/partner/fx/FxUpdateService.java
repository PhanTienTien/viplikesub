package com.viplikesub.partner.fx;

import java.math.BigDecimal;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.viplikesub.alert.Alert;
import com.viplikesub.alert.AlertService;
import com.viplikesub.audit.AuditService;
import com.viplikesub.common.ApiException;
import com.viplikesub.partner.snapshot.CatalogRefreshService;
import com.viplikesub.settings.SettingsService;

/**
 * Tự cập nhật tỷ giá (gọi mạng NGOÀI transaction). Lỗi hoặc số bất thường → giữ tỷ giá cũ + cảnh báo. Đổi tỷ giá không
 * bao giờ đổi giá bán; gói có giá vốn vượt giá bán thì tự ngừng bán.
 */
@Service
public class FxUpdateService {

	private final FxRateClient client;
	private final ExchangeRateService rates;
	private final CatalogRefreshService catalog;
	private final SettingsService settings;
	private final AlertService alerts;
	private final AuditService audit;
	private final TransactionTemplate tx;

	public FxUpdateService(FxRateClient client, ExchangeRateService rates, CatalogRefreshService catalog,
			SettingsService settings, AlertService alerts, AuditService audit, TransactionTemplate tx) {
		this.client = client;
		this.rates = rates;
		this.catalog = catalog;
		this.settings = settings;
		this.alerts = alerts;
		this.audit = audit;
		this.tx = tx;
	}

	@Scheduled(fixedDelayString = "${partner.fx.refresh-interval}", initialDelayString = "PT10S")
	void scheduled() {
		if ("USD".equals(rates.currency())) {
			refresh();
		}
	}

	public ExchangeRateService.View refresh() {
		BigDecimal next = null;
		String error = null;
		try {
			next = client.usdSell();
		} catch (FxRateClient.FxException e) {
			error = e.getMessage();
		}
		BigDecimal value = next;
		String fetchError = error;
		tx.executeWithoutResult(s -> {
			String err = fetchError;
			if (value != null && !ExchangeRateService.inRange(value)) {
				err = "Tỷ giá " + value.toPlainString() + " ngoài khoảng hợp lý, không áp dụng";
			} else if (value != null && ExchangeRateService.tooFar(rates.stored(), value)) {
				err = "Tỷ giá " + value.toPlainString() + " lệch quá 5% so với "
						+ rates.stored().toPlainString() + ", không áp dụng. Nếu đúng, hãy nhập tay";
			}
			if (err == null) {
				apply(value, "Vietcombank");
				return;
			}
			// Cùng một lỗi lặp lại chỉ báo 1 lần.
			if (!err.equals(settings.get(ExchangeRateService.LAST_ERROR))) {
				alerts.raise(Alert.Level.WARN, "fx_update_failed", "Cập nhật tỷ giá USD thất bại, giữ tỷ giá cũ: " + err);
			}
			settings.set(ExchangeRateService.LAST_ERROR, err);
		});
		return rates.view();
	}

	@Transactional
	public ExchangeRateService.View setManually(Long adminId, BigDecimal rate, String reason) {
		if (rate == null || !ExchangeRateService.inRange(rate) || rate.stripTrailingZeros().scale() > 2) {
			throw ApiException.field("rate", "Tỷ giá phải từ 15.000 đến 50.000, tối đa 2 số lẻ");
		}
		if (reason == null || reason.isBlank()) {
			throw ApiException.field("reason", "Vui lòng nhập lý do");
		}
		BigDecimal before = rates.stored();
		audit.record(adminId, "EXCHANGE_RATE_SET", "settings", ExchangeRateService.RATE, reason.trim(),
				"before=" + (before == null ? "" : before.toPlainString()) + ";after=" + rate.toPlainString());
		apply(rate, "Nhập tay");
		return rates.view();
	}

	private void apply(BigDecimal rate, String source) {
		BigDecimal before = rates.stored();
		rates.store(rate, source);
		if (before == null || before.compareTo(rate) != 0) {
			catalog.recheckCosts();
		}
	}
}
