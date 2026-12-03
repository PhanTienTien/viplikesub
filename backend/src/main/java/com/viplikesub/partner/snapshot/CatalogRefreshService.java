package com.viplikesub.partner.snapshot;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.viplikesub.alert.Alert;
import com.viplikesub.alert.AlertService;
import com.viplikesub.catalog.PackageStatus;
import com.viplikesub.catalog.Pricing;
import com.viplikesub.catalog.ServicePackage;
import com.viplikesub.catalog.ServicePackageRepository;
import com.viplikesub.common.ApiException;
import com.viplikesub.common.Times;
import com.viplikesub.partner.PartnerException;
import com.viplikesub.partner.PartnerProperties;
import com.viplikesub.partner.Smm17Client;
import com.viplikesub.partner.fx.ExchangeRateService;

/**
 * Tải danh mục smm17 và lưu bản chụp. Lời gọi mạng chạy NGOÀI transaction; tải lỗi / rỗng → không thay đổi gì ngoài
 * việc ghi lại lần tải. Sau lần tải thành công: tự ngừng bán gói bị gỡ / lỗ; không bao giờ đổi giá bán hay tự bật lại.
 */
@Service
public class CatalogRefreshService {

	private static final Logger log = LoggerFactory.getLogger(CatalogRefreshService.class);
	static final int RATE_SCALE = 6;
	static final String REASON_REMOVED = "Đối tác gỡ dịch vụ";
	static final String REASON_TYPE = "Loại dịch vụ đối tác không còn được hỗ trợ";
	static final String REASON_COST = "Giá vốn vượt giá bán";

	private final Smm17Client client;
	private final PartnerProperties props;
	private final PartnerServiceRepository services;
	private final CatalogRunRepository runs;
	private final ServicePackageRepository packages;
	private final AlertService alerts;
	private final TransactionTemplate tx;
	private final ExchangeRateService rates;
	private final AtomicBoolean running = new AtomicBoolean(false);

	public CatalogRefreshService(Smm17Client client, PartnerProperties props, PartnerServiceRepository services,
			CatalogRunRepository runs, ServicePackageRepository packages, AlertService alerts, TransactionTemplate tx,
			ExchangeRateService rates) {
		this.rates = rates;
		this.client = client;
		this.props = props;
		this.services = services;
		this.runs = runs;
		this.packages = packages;
		this.alerts = alerts;
		this.tx = tx;
	}

	public record Result(Long runId, CatalogRun.Outcome outcome, int serviceCount, int removedCount, int stoppedCount,
			String error) {
		static Result of(CatalogRun r) {
			return new Result(r.getId(), r.getOutcome(), r.getServiceCount(), r.getRemovedCount(),
					r.getStoppedCount(), r.getError());
		}
	}

	@Scheduled(fixedDelayString = "${partner.catalog.refresh-interval}",
			initialDelayString = "${partner.catalog.refresh-interval}")
	void scheduled() {
		if (!props.usable()) {
			return;
		}
		try {
			refresh(CatalogRun.Trigger.SCHEDULED);
		} catch (ApiException e) {
			log.info("Bỏ qua lần tải danh mục theo lịch: {}", e.getMessage());
		}
	}

	public Result refresh(CatalogRun.Trigger trigger) {
		if (!running.compareAndSet(false, true)) {
			throw ApiException.conflict("catalog_running", "Đang tải danh mục, vui lòng đợi");
		}
		try {
			LocalDateTime started = Times.now();
			List<Smm17Client.ServiceItem> items;
			try {
				items = client.services(); // NGOÀI transaction
			} catch (PartnerException e) {
				CatalogRun.Outcome outcome = e.getKind() == PartnerException.Kind.EMPTY ? CatalogRun.Outcome.EMPTY
						: CatalogRun.Outcome.FAILED;
				return tx.execute(s -> {
					CatalogRun run = runs.save(
							new CatalogRun(trigger, started, Times.now(), outcome, 0, 0, 0, e.getMessage()));
					alerts.raise(Alert.Level.WARN, "catalog_refresh_failed",
							"Tải danh mục đối tác thất bại, không thay đổi gì: " + e.getMessage());
					return Result.of(run);
				});
			}
			return tx.execute(s -> apply(trigger, started, items));
		} finally {
			running.set(false);
		}
	}

	private record Before(BigDecimal rate, long min, long max) {
	}

	private Result apply(CatalogRun.Trigger trigger, LocalDateTime started, List<Smm17Client.ServiceItem> items) {
		LocalDateTime now = Times.now();
		Map<String, Smm17Client.ServiceItem> incoming = new LinkedHashMap<>();
		for (Smm17Client.ServiceItem i : items) {
			incoming.put(i.serviceId(), i);
		}

		Map<String, PartnerService> all = new HashMap<>();
		Map<String, Before> before = new HashMap<>();
		for (PartnerService s : services.findAll()) {
			all.put(s.getServiceId(), s);
			if (s.isPresent()) {
				before.put(s.getServiceId(), new Before(s.getRate(), s.getMinQty(), s.getMaxQty()));
			}
		}

		for (Smm17Client.ServiceItem i : incoming.values()) {
			PartnerService s = all.computeIfAbsent(i.serviceId(), id -> new PartnerService(id, now));
			// Làm tròn LÊN về 6 số lẻ: giá vốn không bao giờ bị ghi thấp hơn thực tế.
			BigDecimal rate = i.rate().setScale(RATE_SCALE, RoundingMode.CEILING);
			s.apply(truncate(i.name(), 500), truncate(i.type(), 50), truncate(i.category(), 255), rate, i.min(),
					i.max(), i.refill(), now);
		}
		int removed = 0;
		for (PartnerService s : all.values()) {
			if (s.isPresent() && !incoming.containsKey(s.getServiceId())) {
				s.markRemoved(now);
				removed++;
			}
		}
		services.saveAll(all.values());

		int stopped = checkPackages(all, before);
		CatalogRun run = runs.save(new CatalogRun(trigger, started, Times.now(), CatalogRun.Outcome.OK,
				incoming.size(), removed, stopped, null));
		return Result.of(run);
	}

	/** Kiểm lại giá vốn sau khi đổi tỷ giá (trong transaction của nơi gọi, không gọi mạng). */
	@Transactional(propagation = Propagation.MANDATORY)
	public int recheckCosts() {
		Map<String, PartnerService> all = new HashMap<>();
		services.findAll().forEach(s -> all.put(s.getServiceId(), s));
		return checkPackages(all, Map.of());
	}

	/** Tự ngừng bán gói không còn an toàn; cảnh báo khi giá vốn tăng / giới hạn đổi. Trả số gói bị ngừng. */
	private int checkPackages(Map<String, PartnerService> all, Map<String, Before> before) {
		int stopped = 0;
		BigDecimal vndPer = rates.costFactor().orElse(null);
		for (ServicePackage p : packages.findByStatusNot(PackageStatus.STOPPED)) {
			PartnerService s = all.get(p.getPartnerServiceId());
			String reason = null;
			BigDecimal cost = null;
			BigDecimal lowest = p.lowestPrice();
			if (s == null || !s.isPresent()) {
				reason = REASON_REMOVED;
			} else if (!s.isSellable()) {
				reason = REASON_TYPE;
			} else {
				cost = vndPer == null ? null : Pricing.costPerUnit(s.getRate(), vndPer);
				if (cost != null && cost.compareTo(lowest) > 0) {
					reason = REASON_COST + " (giá vốn " + plain(cost) + "đ > giá bán thấp nhất " + plain(lowest) + "đ)";
				}
			}

			String label = "Gói #" + p.getId() + " \"" + p.getName() + "\" (dịch vụ " + p.getPartnerServiceId() + ")";
			if (reason != null) {
				boolean wasActive = p.getStatus() == PackageStatus.ACTIVE;
				p.stop(reason);
				stopped++;
				alerts.raise(wasActive ? Alert.Level.CRITICAL : Alert.Level.WARN, "package_stopped",
						label + " đã tự ngừng bán: " + reason);
				continue;
			}

			Before b = before.get(s.getServiceId());
			if (b != null && s.getRate().compareTo(b.rate()) > 0) {
				alerts.raise(Alert.Level.WARN, "partner_price_up", label + ": giá gốc đối tác tăng từ " + plain(b.rate())
						+ " lên " + plain(s.getRate()) + " / 1000, vẫn còn lãi. Giá bán không tự đổi.");
			}
			if (cost != null && cost.compareTo(lowest) == 0) {
				alerts.raise(Alert.Level.WARN, "package_no_margin", label + ": giá vốn bằng giá bán thấp nhất, hết lãi.");
			}
			if (b != null && (b.min() != s.getMinQty() || b.max() != s.getMaxQty())) {
				alerts.raise(Alert.Level.WARN, "partner_limits_changed", label + ": giới hạn đối tác đổi từ "
						+ b.min() + "–" + b.max() + " thành " + s.getMinQty() + "–" + s.getMaxQty() + ".");
			}
		}
		return stopped;
	}

	private static String plain(BigDecimal v) {
		return v.stripTrailingZeros().toPlainString();
	}

	private static String truncate(String s, int max) {
		return s.length() > max ? s.substring(0, max) : s;
	}
}
