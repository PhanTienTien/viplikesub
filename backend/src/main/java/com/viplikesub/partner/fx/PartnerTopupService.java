package com.viplikesub.partner.fx;

import java.math.BigDecimal;
import java.math.RoundingMode;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.viplikesub.alert.Alert;
import com.viplikesub.alert.AlertService;
import com.viplikesub.audit.AuditService;
import com.viplikesub.common.ApiException;
import com.viplikesub.common.Times;
import com.viplikesub.partner.snapshot.CatalogRefreshService;

/**
 * Ghi lần admin nạp tiền vào smm17. Tỷ giá lần nạp gần nhất thành tỷ giá giá vốn: đổi tỷ giá không đổi giá bán, gói có
 * giá vốn vượt giá bán thì tự ngừng bán (không tự bật lại). Không gọi mạng.
 */
@Service
public class PartnerTopupService {

	static final BigDecimal MIN_VND = new BigDecimal("10000");
	static final BigDecimal MAX_VND = new BigDecimal("1000000000");
	static final int VND_SCALE = 2;
	static final int USD_SCALE = 6;
	static final int RATE_SCALE = 2;

	private final PartnerTopupRepository repo;
	private final ExchangeRateService rates;
	private final CatalogRefreshService catalog;
	private final AuditService audit;
	private final AlertService alerts;

	public PartnerTopupService(PartnerTopupRepository repo, ExchangeRateService rates, CatalogRefreshService catalog,
			AuditService audit, AlertService alerts) {
		this.repo = repo;
		this.rates = rates;
		this.catalog = catalog;
		this.audit = audit;
		this.alerts = alerts;
	}

	/** Tỷ giá lần nạp = VNĐ / USD, làm tròn LÊN 0,01đ (giá vốn không bao giờ thấp hơn thực tế). */
	static BigDecimal rateOf(BigDecimal vnd, BigDecimal usd) {
		return vnd.divide(usd, RATE_SCALE, RoundingMode.CEILING);
	}

	public record Recorded(PartnerTopup topup, BigDecimal deviationPercent, int stoppedPackages) {
	}

	@Transactional
	public Recorded record(Long adminId, BigDecimal vnd, BigDecimal usd, String note) {
		if (!"USD".equals(rates.currency())) {
			throw ApiException.conflict("partner_not_usd", "Đối tác đang tính tiền bằng " + rates.currency()
					+ ", không cần ghi tỷ giá lần nạp");
		}
		if (vnd == null || vnd.compareTo(MIN_VND) < 0 || vnd.compareTo(MAX_VND) > 0
				|| vnd.stripTrailingZeros().scale() > VND_SCALE) {
			throw ApiException.field("vndAmount", "Số tiền đã trả phải từ 10.000đ đến 1.000.000.000đ, tối đa 2 số lẻ");
		}
		if (usd == null || usd.signum() <= 0 || usd.stripTrailingZeros().scale() > USD_SCALE) {
			throw ApiException.field("usdAmount", "Số USD nhận được phải lớn hơn 0, tối đa 6 số lẻ");
		}
		String n = note == null ? "" : note.trim();
		if (n.isEmpty()) {
			throw ApiException.field("note", "Vui lòng nhập ghi chú");
		}
		if (n.length() > PartnerTopup.NOTE_MAX) {
			throw ApiException.field("note", "Ghi chú tối đa 500 ký tự");
		}
		BigDecimal rate = rateOf(vnd, usd);
		if (!ExchangeRateService.inRange(rate)) {
			throw ApiException.field("usdAmount", "Tỷ giá tính ra " + rate.toPlainString()
					+ "đ/USD nằm ngoài 15.000–50.000: kiểm tra lại số VNĐ và số USD");
		}

		BigDecimal before = rates.costFactor().orElse(null);
		PartnerTopup t = repo.save(new PartnerTopup(vnd, usd, rate, n, adminId, Times.now()));
		audit.record(adminId, "PARTNER_TOPUP_RECORDED", "partner_topups", t.getId(), n,
				"vnd=" + vnd.toPlainString() + ";usd=" + usd.toPlainString() + ";rate=" + rate.toPlainString()
						+ ";before=" + (before == null ? "" : before.stripTrailingZeros().toPlainString()));

		BigDecimal dev = ExchangeRateService.deviationPercent(rate, rates.stored());
		if (ExchangeRateService.tooFarFromBank(dev)) {
			alerts.raise(Alert.Level.WARN, "partner_topup_rate_far", "Tỷ giá lần nạp smm17 " + rate.toPlainString()
					+ "đ/USD lệch " + dev.toPlainString() + "% so với Vietcombank " + rates.stored().toPlainString()
					+ "đ/USD. Kiểm tra lại số đã ghi");
		}
		int stopped = before == null || before.compareTo(rate) != 0 ? catalog.recheckCosts() : 0;
		return new Recorded(t, dev, stopped);
	}

	@Transactional(readOnly = true)
	public Page<PartnerTopup> list(Pageable pageable) {
		return repo.findAll(pageable);
	}
}
