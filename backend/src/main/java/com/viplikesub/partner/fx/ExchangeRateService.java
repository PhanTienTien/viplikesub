package com.viplikesub.partner.fx;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import org.springframework.stereotype.Service;

import com.viplikesub.common.ApiException;
import com.viplikesub.common.Times;
import com.viplikesub.settings.SettingsService;

/**
 * Quy tiền đối tác ra VNĐ từ tỷ giá đã lưu. Không gọi mạng. Có lần nạp smm17 thì dùng tỷ giá lần nạp gần nhất (số tiền
 * thật đã bỏ ra) cho cả giá vốn lẫn số dư; chưa có thì dùng Vietcombank (giá vốn cộng {@link #COST_BUFFER}).
 */
@Service
public class ExchangeRateService {

	public static final String CURRENCY = "partner.currency";
	public static final String RATE = "fx.usd_vnd";
	public static final String RATE_AT = "fx.usd_vnd_at";
	public static final String SOURCE = "fx.source";
	public static final String LAST_ERROR = "fx.last_error";

	/** Cộng thêm 1% vào tỷ giá khi tính giá vốn: đối tác quy đổi cao hơn giá bán ngân hàng. */
	public static final BigDecimal COST_BUFFER = new BigDecimal("1.01");
	/** Ngoài khoảng này chắc chắn là dữ liệu sai. */
	public static final BigDecimal MIN = new BigDecimal("15000");
	public static final BigDecimal MAX = new BigDecimal("50000");
	/** Lần lấy tự động lệch quá 5% so với tỷ giá đang dùng thì không áp dụng. */
	static final BigDecimal MAX_CHANGE = new BigDecimal("0.05");
	/** Tỷ giá lần nạp lệch Vietcombank quá 5% thì cảnh báo (vẫn lưu). */
	static final BigDecimal TOPUP_WARN_PERCENT = new BigDecimal("5");
	static final int MAX_AGE_DAYS = 7;

	public enum CostSource {
		TOPUP, BANK
	}

	private final SettingsService settings;
	private final PartnerTopupRepository topups;

	public ExchangeRateService(SettingsService settings, PartnerTopupRepository topups) {
		this.settings = settings;
		this.topups = topups;
	}

	/** Lần nạp smm17 gần nhất, nếu có. */
	public Optional<PartnerTopup> latestTopup() {
		return topups.findTopByOrderByIdDesc();
	}

	public String currency() {
		return settings.get(CURRENCY);
	}

	/** Tỷ giá đã lưu (1 USD = ? đ), null nếu chưa có. */
	public BigDecimal stored() {
		String v = settings.get(RATE);
		return v.isBlank() ? null : new BigDecimal(v);
	}

	/** Hệ số tính giá vốn. Rỗng = chưa biết giá vốn VNĐ: không được nhập dịch vụ / bật bán. */
	public Optional<BigDecimal> costFactor() {
		return factor(COST_BUFFER);
	}

	/** Nguồn của hệ số giá vốn (null nếu chưa có hoặc đối tác tính VNĐ). */
	public CostSource costSource() {
		if (!"USD".equals(currency())) {
			return null;
		}
		if (latestTopup().isPresent()) {
			return CostSource.TOPUP;
		}
		return stored() == null ? null : CostSource.BANK;
	}

	public BigDecimal requireCostFactor() {
		return costFactor().orElseThrow(() -> ApiException.conflict("no_exchange_rate",
				"Chưa có tỷ giá USD. Vào trang Đối tác để cập nhật tỷ giá trước"));
	}

	/** Quy số dư đối tác ra VNĐ, làm tròn XUỐNG. */
	public Optional<BigDecimal> toVnd(BigDecimal amount) {
		return factor(BigDecimal.ONE).map(f -> amount.multiply(f).setScale(2, RoundingMode.FLOOR));
	}

	/** Lần nạp gần nhất thắng (không cộng dự phòng: đó là số tiền thật). Không có thì dùng Vietcombank × buffer. */
	private Optional<BigDecimal> factor(BigDecimal buffer) {
		if ("VND".equals(currency())) {
			return Optional.of(BigDecimal.ONE);
		}
		if (!"USD".equals(currency())) {
			return Optional.empty();
		}
		Optional<PartnerTopup> t = latestTopup();
		if (t.isPresent()) {
			return Optional.of(t.get().getRate());
		}
		BigDecimal r = stored();
		return "USD".equals(currency()) && r != null ? Optional.of(r.multiply(buffer)) : Optional.empty();
	}

	/**
	 * Đủ an toàn để nhận đơn: đối tác dùng đúng tiền tệ, có tỷ giá; tỷ giá Vietcombank chưa quá cũ, trừ khi giá vốn đã
	 * lấy theo lần nạp (số tiền thật, không phụ thuộc ngân hàng).
	 */
	public boolean usable(String partnerCurrency) {
		if (!currency().equals(partnerCurrency) || costFactor().isEmpty()) {
			return false;
		}
		return "VND".equals(currency()) || costSource() == CostSource.TOPUP || !stale();
	}

	public boolean stale() {
		String at = settings.get(RATE_AT);
		if (at.isBlank()) {
			return true;
		}
		LocalDateTime t = OffsetDateTime.parse(at).withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
		return t.isBefore(Times.now().minusDays(MAX_AGE_DAYS));
	}

	static boolean inRange(BigDecimal r) {
		return r.compareTo(MIN) >= 0 && r.compareTo(MAX) <= 0;
	}

	static boolean tooFar(BigDecimal current, BigDecimal next) {
		return current != null && next.subtract(current).abs().compareTo(current.multiply(MAX_CHANGE)) > 0;
	}

	void store(BigDecimal rate, String source) {
		settings.set(RATE, rate.stripTrailingZeros().toPlainString());
		settings.set(RATE_AT, Times.iso(Times.now()));
		settings.set(SOURCE, source);
		settings.set(LAST_ERROR, "");
	}

	/** % lệch của tỷ giá lần nạp so với Vietcombank (2 số lẻ, có dấu); null nếu thiếu một trong hai. */
	public static BigDecimal deviationPercent(BigDecimal topupRate, BigDecimal bankRate) {
		if (topupRate == null || bankRate == null || bankRate.signum() == 0) {
			return null;
		}
		return topupRate.subtract(bankRate).multiply(BigDecimal.valueOf(100)).divide(bankRate, 2, RoundingMode.HALF_UP);
	}

	static boolean tooFarFromBank(BigDecimal deviationPercent) {
		return deviationPercent != null && deviationPercent.abs().compareTo(TOPUP_WARN_PERCENT) > 0;
	}

	/**
	 * rate / at / source / stale: tỷ giá Vietcombank. costRate: hệ số giá vốn đang dùng (lần nạp hoặc Vietcombank × 1,01).
	 * balanceRate: tỷ giá quy số dư / chi phí đơn ra VNĐ. stale chỉ chặn đơn khi costSource = BANK.
	 */
	public record View(String currency, String rate, String costRate, String at, String source, String lastError,
			boolean stale, CostSource costSource, String balanceRate, String topupRate, String topupAt,
			String deviationPercent) {
	}

	public View view() {
		BigDecimal r = stored();
		Optional<PartnerTopup> t = "USD".equals(currency()) ? latestTopup() : Optional.empty();
		BigDecimal dev = t.map(x -> deviationPercent(x.getRate(), r)).orElse(null);
		return new View(currency(), r == null ? null : r.toPlainString(), plain(costFactor().orElse(null)),
				blank(RATE_AT), blank(SOURCE), blank(LAST_ERROR), "USD".equals(currency()) && stale(), costSource(),
				plain(factor(BigDecimal.ONE).orElse(null)), t.map(x -> plain(x.getRate())).orElse(null),
				t.map(x -> Times.iso(x.getCreatedAt())).orElse(null), plain(dev));
	}

	private static String plain(BigDecimal v) {
		return v == null ? null : v.stripTrailingZeros().toPlainString();
	}

	private String blank(String key) {
		String v = settings.get(key);
		return v.isBlank() ? null : v;
	}
}
