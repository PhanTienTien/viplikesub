package com.viplikesub.partner;

import java.math.BigDecimal;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.viplikesub.common.Times;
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

	private final Smm17Client client;
	private final PartnerProperties props;
	private final SettingsService settings;
	private final CatalogRunRepository runs;
	private final PartnerServiceRepository services;
	private final TransactionTemplate tx;

	public PartnerStatusService(Smm17Client client, PartnerProperties props, SettingsService settings,
			CatalogRunRepository runs, PartnerServiceRepository services, TransactionTemplate tx) {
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
				settings.set(BALANCE, b.balance().toPlainString());
				settings.set(CURRENCY, b.currency());
				settings.set(BALANCE_AT, now);
				settings.set(LAST_ERROR, "");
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

	/** Số dư đo gần nhất (null nếu chưa đo được). Dùng ở CP3 để chặn đơn khi số dư thấp. */
	public BigDecimal lastBalance() {
		String v = settings.get(BALANCE);
		return v.isBlank() ? null : new BigDecimal(v);
	}

	private static String blankToNull(String s) {
		return s == null || s.isBlank() ? null : s;
	}
}
