package com.viplikesub.catalog;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.viplikesub.audit.AuditService;
import com.viplikesub.common.ApiException;
import com.viplikesub.common.Times;
import com.viplikesub.partner.fx.ExchangeRateService;
import com.viplikesub.partner.snapshot.PartnerService;
import com.viplikesub.partner.snapshot.PartnerServiceRepository;
import com.viplikesub.settings.SettingsService;

/**
 * Nhập dịch vụ smm17 từ bản chụp: mỗi dịch vụ = 1 sản phẩm + 1 gói ĐANG ẨN (HIDDEN) cho tới khi admin rà và bật.
 * Chỉ nhập loại Default / Custom Comments. Không gọi mạng (dùng bản chụp trong DB).
 */
@Service
public class ImportService {

	static final int MAX_PER_IMPORT = 200;

	private final PartnerServiceRepository partnerServices;
	private final WebCategoryRepository categories;
	private final ProductRepository products;
	private final ServicePackageRepository packages;
	private final AuditService audit;
	private final SettingsService settings;
	private final ExchangeRateService rates;

	public ImportService(PartnerServiceRepository partnerServices, WebCategoryRepository categories,
			ProductRepository products, ServicePackageRepository packages, AuditService audit,
			SettingsService settings, ExchangeRateService rates) {
		this.rates = rates;
		this.partnerServices = partnerServices;
		this.categories = categories;
		this.products = products;
		this.packages = packages;
		this.audit = audit;
		this.settings = settings;
	}

	/** % lãi mặc định admin đặt trong Cài đặt (mặc định ban đầu 30). */
	public BigDecimal defaultMargin() {
		String v = settings.get("catalog.default_margin");
		return v.isBlank() ? Pricing.DEFAULT_MARGIN_PERCENT : new BigDecimal(v);
	}

	public record Imported(String serviceId, Long productId, Long packageId, String unitPrice) {
	}

	public record Skipped(String serviceId, String reason) {
	}

	public record Result(List<Imported> imported, List<Skipped> skipped) {
	}

	/** Số lẻ tối đa của giá đơn vị (cột DECIMAL(18,4)). */
	static final int MAX_UNIT_SCALE = 4;

	/** Gọi nội bộ sang bản 6 tham số không qua proxy, nên chính hàm này phải mở transaction. */
	@Transactional
	public Result importServices(Long adminId, List<String> serviceIds, Long categoryId, BigDecimal marginPercent,
			boolean allowDuplicate) {
		return importServices(adminId, serviceIds, categoryId, marginPercent, allowDuplicate, Map.of());
	}

	/**
	 * @param unitPrices giá bán đơn vị admin sửa tay theo mã dịch vụ (tuỳ chọn). Dịch vụ không có trong map dùng giá
	 *                   tính theo % lãi. Giá sửa tay phải &gt; 0, tối đa 4 số lẻ, không thấp hơn giá vốn.
	 */
	@Transactional
	public Result importServices(Long adminId, List<String> serviceIds, Long categoryId, BigDecimal marginPercent,
			boolean allowDuplicate, Map<String, BigDecimal> unitPrices) {
		Map<String, BigDecimal> manual = unitPrices == null ? Map.of() : unitPrices;
		for (BigDecimal v : manual.values()) {
			if (v == null || v.signum() <= 0 || v.stripTrailingZeros().scale() > MAX_UNIT_SCALE) {
				throw ApiException.field("unitPrices", "Giá bán phải lớn hơn 0 và tối đa 4 số lẻ mỗi lượt");
			}
		}
		if (serviceIds == null || serviceIds.isEmpty()) {
			throw ApiException.field("serviceIds", "Chọn ít nhất một dịch vụ");
		}
		if (serviceIds.size() > MAX_PER_IMPORT) {
			throw ApiException.field("serviceIds", "Tối đa " + MAX_PER_IMPORT + " dịch vụ mỗi lần nhập");
		}
		BigDecimal margin = marginPercent == null ? defaultMargin() : marginPercent;
		if (margin.signum() < 0 || margin.compareTo(Pricing.MAX_MARGIN_PERCENT) > 0) {
			throw ApiException.field("marginPercent", "Lãi phải trong khoảng 0–500%");
		}
		WebCategory category = categories.findById(categoryId == null ? -1L : categoryId)
				.orElseThrow(() -> ApiException.field("categoryId", "Chọn danh mục web"));

		BigDecimal vndPer = rates.requireCostFactor();
		List<String> ids = new ArrayList<>(new LinkedHashSet<>(serviceIds));
		Map<String, PartnerService> found = partnerServices.findAllById(ids).stream()
				.collect(Collectors.toMap(PartnerService::getServiceId, Function.identity()));

		List<Imported> imported = new ArrayList<>();
		List<Skipped> skipped = new ArrayList<>();
		List<String> manualLog = new ArrayList<>();
		for (String id : ids) {
			PartnerService s = found.get(id);
			BigDecimal manualPrice = manual.get(id);
			if (s == null) {
				skipped.add(new Skipped(id, "Không có trong bản chụp danh mục"));
			} else if (!s.isPresent()) {
				skipped.add(new Skipped(id, "Đối tác đã gỡ dịch vụ"));
			} else if (!s.isSellable()) {
				skipped.add(new Skipped(id, "Loại \"" + s.getType() + "\" không được phép bán"));
			} else if (!allowDuplicate && packages.existsByPartnerServiceId(id)) {
				skipped.add(new Skipped(id, "Đã nhập trước đó"));
			} else if (manualPrice != null && manualPrice.compareTo(Pricing.costPerUnit(s.getRate(), vndPer)) < 0) {
				skipped.add(new Skipped(id, "Giá bán thấp hơn giá vốn"));
			} else {
				Product product = products.save(new Product(category.getId(), s.getName(), null, Times.now()));
				BigDecimal price = manualPrice != null ? manualPrice.stripTrailingZeros()
						: Pricing.sellUnitPrice(s.getRate(), vndPer, margin);
				if (price.scale() < 0) {
					price = price.setScale(0);
				}
				if (manualPrice != null) {
					manualLog.add(id + ":" + price.toPlainString());
				}
				ServicePackage p = packages.save(new ServicePackage(product.getId(), s.getName(), s.getServiceId(),
						s.getType(), price, s.getMinQty(), s.getMaxQty(), s.isRefill(), Times.now()));
				imported.add(new Imported(id, product.getId(), p.getId(), price.toPlainString()));
			}
		}
		if (!imported.isEmpty()) {
			audit.record(adminId, "CATALOG_IMPORT", "category", category.getId(), null,
					"margin=" + margin.toPlainString() + ";services="
							+ imported.stream().map(Imported::serviceId).collect(Collectors.joining(","))
							+ (manualLog.isEmpty() ? "" : ";manualPrices=" + String.join(",", manualLog)));
		}
		return new Result(imported, skipped);
	}
}
