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

/** Quy tiền đối tác ra VNĐ từ tỷ giá đã lưu. Không gọi mạng. */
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
	static final int MAX_AGE_DAYS = 7;

	private final SettingsService settings;

	public ExchangeRateService(SettingsService settings) {
		this.settings = settings;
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

	public BigDecimal requireCostFactor() {
		return costFactor().orElseThrow(() -> ApiException.conflict("no_exchange_rate",
				"Chưa có tỷ giá USD. Vào trang Đối tác để cập nhật tỷ giá trước"));
	}

	/** Quy số dư đối tác ra VNĐ, làm tròn XUỐNG. */
	public Optional<BigDecimal> toVnd(BigDecimal amount) {
		return factor(BigDecimal.ONE).map(f -> amount.multiply(f).setScale(2, RoundingMode.FLOOR));
	}

	private Optional<BigDecimal> factor(BigDecimal buffer) {
		if ("VND".equals(currency())) {
			return Optional.of(BigDecimal.ONE);
		}
		BigDecimal r = stored();
		return "USD".equals(currency()) && r != null ? Optional.of(r.multiply(buffer)) : Optional.empty();
	}

	/** Đủ an toàn để nhận đơn: đối tác dùng đúng tiền tệ, có tỷ giá và tỷ giá chưa quá cũ. */
	public boolean usable(String partnerCurrency) {
		if (!currency().equals(partnerCurrency) || costFactor().isEmpty()) {
			return false;
		}
		return "VND".equals(currency()) || !stale();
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

	public record View(String currency, String rate, String costRate, String at, String source, String lastError,
			boolean stale) {
	}

	public View view() {
		BigDecimal r = stored();
		return new View(currency(), r == null ? null : r.toPlainString(),
				r == null ? null : r.multiply(COST_BUFFER).stripTrailingZeros().toPlainString(), blank(RATE_AT),
				blank(SOURCE), blank(LAST_ERROR), "USD".equals(currency()) && stale());
	}

	private String blank(String key) {
		String v = settings.get(key);
		return v.isBlank() ? null : v;
	}
}
