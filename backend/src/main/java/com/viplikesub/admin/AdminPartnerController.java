package com.viplikesub.admin;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.viplikesub.auth.AuthUser;
import com.viplikesub.catalog.ImportService;
import com.viplikesub.catalog.Pricing;
import com.viplikesub.catalog.ServicePackageRepository;
import com.viplikesub.common.PageResponse;
import com.viplikesub.common.Times;
import com.viplikesub.partner.PartnerStatusService;
import com.viplikesub.partner.fx.ExchangeRateService;
import com.viplikesub.partner.fx.FxUpdateService;
import com.viplikesub.partner.snapshot.CatalogRefreshService;
import com.viplikesub.partner.snapshot.CatalogRun;
import com.viplikesub.partner.snapshot.PartnerService;
import com.viplikesub.partner.snapshot.PartnerServiceRepository;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

/** Màn "Đối tác" và "Dịch vụ smm17" của admin. Không bao giờ trả API key. */
@RestController
@RequestMapping("/api/admin/partner")
public class AdminPartnerController {

	private final PartnerStatusService status;
	private final CatalogRefreshService refresh;
	private final PartnerServiceRepository services;
	private final ServicePackageRepository packages;
	private final ImportService importer;
	private final ExchangeRateService rates;
	private final FxUpdateService fx;

	public AdminPartnerController(PartnerStatusService status, CatalogRefreshService refresh,
			PartnerServiceRepository services, ServicePackageRepository packages, ImportService importer,
			ExchangeRateService rates, FxUpdateService fx) {
		this.rates = rates;
		this.fx = fx;
		this.status = status;
		this.refresh = refresh;
		this.services = services;
		this.packages = packages;
		this.importer = importer;
	}

	public record RunResponse(Long id, CatalogRun.Trigger trigger, CatalogRun.Outcome outcome, String startedAt,
			String finishedAt, int serviceCount, int removedCount, int stoppedCount, String error) {
		static RunResponse of(CatalogRun r) {
			return r == null ? null
					: new RunResponse(r.getId(), r.getTrigger(), r.getOutcome(), Times.iso(r.getStartedAt()),
							Times.iso(r.getFinishedAt()), r.getServiceCount(), r.getRemovedCount(),
							r.getStoppedCount(), r.getError());
		}
	}

	public record StatusResponse(boolean enabled, boolean keyConfigured, String balance, String currency,
			String balanceAt, String lastError, String lastErrorAt, RunResponse lastRun, RunResponse lastOkRun,
			long servicesPresent, int ratePer) {
		static StatusResponse of(PartnerStatusService.Status s) {
			return new StatusResponse(s.enabled(), s.keyConfigured(), s.balance(), s.currency(), s.balanceAt(),
					s.lastError(), s.lastErrorAt(), RunResponse.of(s.lastRun()), RunResponse.of(s.lastOkRun()),
					s.servicesPresent(), Pricing.RATE_PER);
		}
	}

	public record ServiceRow(String serviceId, String name, String type, String category, String rate,
			String costPerUnit, String estimatedPrice, long min, long max, boolean refill, boolean present,
			boolean sellable, long importedCount, String lastSeenAt) {
	}

	public record ImportRequest(@NotEmpty(message = "Chọn ít nhất một dịch vụ") List<String> serviceIds,
			@NotNull(message = "Chọn danh mục web") Long categoryId, BigDecimal marginPercent, Boolean allowDuplicate,
			Map<String, BigDecimal> unitPrices) {
	}

	@GetMapping
	public StatusResponse get() {
		return StatusResponse.of(status.status());
	}

	@PostMapping("/check")
	public StatusResponse check() {
		return StatusResponse.of(status.check());
	}

	public record RateRequest(BigDecimal rate, String reason) {
	}

	@GetMapping("/exchange-rate")
	public ExchangeRateService.View exchangeRate() {
		return rates.view();
	}

	@PostMapping("/exchange-rate/refresh")
	public ExchangeRateService.View refreshRate() {
		return fx.refresh();
	}

	@PostMapping("/exchange-rate")
	public ExchangeRateService.View setRate(@AuthenticationPrincipal AuthUser me, @RequestBody RateRequest r) {
		return fx.setManually(me.id(), r.rate(), r.reason());
	}

	@PostMapping("/catalog/refresh")
	public RunResponse refreshCatalog() {
		CatalogRefreshService.Result r = refresh.refresh(CatalogRun.Trigger.MANUAL);
		return new RunResponse(r.runId(), CatalogRun.Trigger.MANUAL, r.outcome(), null, null, r.serviceCount(),
				r.removedCount(), r.stoppedCount(), r.error());
	}

	@GetMapping("/services/categories")
	public List<String> categories() {
		return services.presentCategories();
	}

	@GetMapping("/services")
	public PageResponse<ServiceRow> list(@RequestParam(required = false) String q,
			@RequestParam(required = false) String category, @RequestParam(required = false) String type,
			@RequestParam(required = false) Boolean refill, @RequestParam(required = false) Boolean present,
			@RequestParam(required = false) BigDecimal margin, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "50") int size) {
		String like = q == null || q.isBlank() ? null : "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
		String exact = q == null || q.isBlank() ? null : q.trim();
		BigDecimal m = margin == null || margin.signum() < 0 || margin.compareTo(Pricing.MAX_MARGIN_PERCENT) > 0
				? importer.defaultMargin() : margin;
		Page<PartnerService> result = services.search(like, exact, blank(category), blank(type), refill, present,
				PageResponse.request(page, size, Sort.by("category", "serviceId")));

		Map<String, Long> counts = new HashMap<>();
		List<String> ids = result.getContent().stream().map(PartnerService::getServiceId).toList();
		if (!ids.isEmpty()) {
			for (Object[] row : packages.countByPartnerServiceIds(ids)) {
				counts.put((String) row[0], ((Number) row[1]).longValue());
			}
		}
		BigDecimal vndPer = rates.costFactor().orElse(null);
		return PageResponse.of(result, s -> new ServiceRow(s.getServiceId(), s.getName(), s.getType(),
				s.getCategory(), plain(s.getRate()), vndPer == null ? null : plain(Pricing.costPerUnit(s.getRate(), vndPer)),
				vndPer == null ? null : Pricing.sellUnitPrice(s.getRate(), vndPer, m).toPlainString(), s.getMinQty(), s.getMaxQty(), s.isRefill(),
				s.isPresent(), s.isSellable(), counts.getOrDefault(s.getServiceId(), 0L),
				Times.iso(s.getLastSeenAt())));
	}

	@PostMapping("/services/import")
	public ImportService.Result importServices(@AuthenticationPrincipal AuthUser me,
			@Valid @RequestBody ImportRequest req) {
		return importer.importServices(me.id(), req.serviceIds(), req.categoryId(), req.marginPercent(),
				Boolean.TRUE.equals(req.allowDuplicate()), req.unitPrices());
	}

	private static String blank(String s) {
		return s == null || s.isBlank() ? null : s;
	}

	private static String plain(BigDecimal v) {
		return v.stripTrailingZeros().toPlainString();
	}
}
