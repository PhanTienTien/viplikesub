package com.viplikesub.partner;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.viplikesub.alert.Alert;
import com.viplikesub.alert.AlertService;
import com.viplikesub.common.Times;
import com.viplikesub.partner.fx.ExchangeRateService;
import com.viplikesub.partner.snapshot.CatalogRun;
import com.viplikesub.partner.snapshot.CatalogRunRepository;
import com.viplikesub.partner.snapshot.PartnerServiceRepository;
import com.viplikesub.settings.SettingsService;

/** Đo số dư smm17 (mỗi 10 phút + nút tay) và tổng hợp trạng thái kết nối cho admin. Không bao giờ trả key. */
@Service
public class PartnerStatusService {

	public static final String BALANCE = "partner.balance";
	public static final String CURRENCY = "partner.balance_currency";
	public static final String BALANCE_AT = "partner.balance_at";
	public static final String LAST_ERROR = "partner.last_error";
	public static final String LAST_ERROR_AT = "partner.last_error_at";
	public static final String WARN_THRESHOLD = "balance.warn_threshold";
	public static final String STOP_THRESHOLD = "balance.stop_threshold";
	public static final String MAX_AGE_MINUTES = "balance.max_age_minutes";
	static final String WARNED = "partner.balance_warned";
	static final String STOPPED = "partner.balance_stopped";

	private final Smm17Client client;
	private final PartnerProperties props;
	private final SettingsService settings;
	private final CatalogRunRepository runs;
	private final PartnerServiceRepository services;
	private final TransactionTemplate tx;
	private final AlertService alerts;
	private final ExchangeRateService rates;

	public PartnerStatusService(Smm17Client client, PartnerProperties props, SettingsService settings,
			CatalogRunRepository runs, PartnerServiceRepository services, TransactionTemplate tx, AlertService alerts,
			ExchangeRateService rates) {
		this.rates = rates;
		this.alerts = alerts;
		this.client = client;
		this.props = props;
		this.settings = settings;
		this.runs = runs;
		this.services = services;
		this.tx = tx;
	}

	public record Status(boolean enabled, boolean keyConfigured, String balance, String currency, String balanceAt,
			String lastError, String lastErrorAt, CatalogRun lastRun, CatalogRun lastOkRun, long servicesPresent) {
	}

	@Scheduled(fixedDelayString = "${partner.balance.check-interval}", initialDelayString = "PT30S")
	void scheduled() {
		if (props.usable()) {
			check();
		}
	}

	/** Gọi `balance` NGOÀI transaction, rồi lưu kết quả trong transaction ngắn. */
	public Status check() {
		String now = Times.iso(Times.now());
		try {
			Smm17Client.Balance b = client.balance();
			tx.executeWithoutResult(s -> {
				checkCurrency(b.currency());
				settings.set(BALANCE, b.balance().toPlainString());
				settings.set(CURRENCY, b.currency());
				settings.set(BALANCE_AT, now);
				settings.set(LAST_ERROR, "");
				rates.toVnd(b.balance()).ifPresent(this::checkThresholds);
			});
		} catch (PartnerException e) {
			tx.executeWithoutResult(s -> {
				settings.set(LAST_ERROR, e.getMessage());
				settings.set(LAST_ERROR_AT, now);
			});
		}
		return status();
	}

	public Status status() {
		return new Status(props.enabled(), !props.apiKey().isEmpty(), blankToNull(settings.get(BALANCE)),
				blankToNull(settings.get(CURRENCY)), blankToNull(settings.get(BALANCE_AT)),
				blankToNull(settings.get(LAST_ERROR)), blankToNull(settings.get(LAST_ERROR_AT)),
				runs.findTopByOrderByIdDesc().orElse(null),
				runs.findTopByOutcomeOrderByIdDesc(CatalogRun.Outcome.OK).orElse(null), services.countByPresentTrue());
	}

	/** Đối tác đổi tiền tệ → báo 1 lần; acceptsOrders() tự từ chối đơn cho tới khi khớp lại. */
	private void checkCurrency(String got) {
		if (!rates.currency().equals(got) && !got.equals(settings.get(CURRENCY))) {
			alerts.raise(Alert.Level.CRITICAL, "partner_currency_mismatch", "Đối tác trả tiền tệ \"" + got
					+ "\" nhưng web đang tính theo " + rates.currency() + ": đang từ chối đơn mới");
		}
	}

	/** Cảnh báo khi số dư vượt xuống ngưỡng; báo 1 lần mỗi lần vượt xuống (cờ trong settings). */
	private void checkThresholds(BigDecimal balance) {
		BigDecimal warn = settings.getDecimal(WARN_THRESHOLD);
		BigDecimal stop = settings.getDecimal(STOP_THRESHOLD);
		boolean belowWarn = balance.compareTo(warn) < 0;
		boolean belowStop = balance.compareTo(stop) < 0;
		if (belowWarn && !"1".equals(settings.get(WARNED))) {
			alerts.raise(Alert.Level.WARN, "partner_balance_low",
					"Số dư đối tác còn " + balance.toPlainString() + "đ, dưới ngưỡng cảnh báo " + warn.toPlainString() + "đ");
		}
		if (belowStop && !"1".equals(settings.get(STOPPED))) {
			alerts.raise(Alert.Level.CRITICAL, "partner_balance_stop", "Số dư đối tác còn " + balance.toPlainString()
					+ "đ, dưới ngưỡng dừng " + stop.toPlainString() + "đ: đang từ chối đơn mới");
		}
		settings.set(WARNED, belowWarn ? "1" : "0");
		settings.set(STOPPED, belowStop ? "1" : "0");
	}

	/** Lần đo thành công gần nhất, quy ra VNĐ (null nếu chưa đo được hoặc chưa có tỷ giá). */
	public record BalanceSnapshot(BigDecimal balance, LocalDateTime measuredAt) {
	}

	public BalanceSnapshot lastBalance() {
		String v = settings.get(BALANCE);
		String at = settings.get(BALANCE_AT);
		if (v.isBlank() || at.isBlank()) {
			return null;
		}
		return rates.toVnd(new BigDecimal(v)).map(vnd -> new BalanceSnapshot(vnd,
				OffsetDateTime.parse(at).withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime())).orElse(null);
	}

	/**
	 * Có nhận đơn mới được không (không gọi mạng): đã đo được số dư trong {@value #MAX_AGE_MINUTES} phút gần nhất và
	 * số dư ≥ ngưỡng dừng.
	 */
	public boolean acceptsOrders() {
		BalanceSnapshot b = lastBalance();
		if (b == null || !rates.usable(settings.get(CURRENCY))) {
			return false;
		}
		long maxAge = settings.getDecimal(MAX_AGE_MINUTES).longValue();
		if (b.measuredAt().isBefore(Times.now().minusMinutes(maxAge))) {
			return false;
		}
		return b.balance().compareTo(settings.getDecimal(STOP_THRESHOLD)) >= 0;
	}

	private static String blankToNull(String s) {
		return s == null || s.isBlank() ? null : s;
	}
}
