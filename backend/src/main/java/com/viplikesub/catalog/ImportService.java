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

	public ImportService(PartnerServiceRepository partnerServices, WebCategoryRepository categories,
			ProductRepository products, ServicePackageRepository packages, AuditService audit,
			SettingsService settings) {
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

	@Transactional
	public Result importServices(Long adminId, List<String> serviceIds, Long categoryId, BigDecimal marginPercent,
			boolean allowDuplicate) {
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

		List<String> ids = new ArrayList<>(new LinkedHashSet<>(serviceIds));
		Map<String, PartnerService> found = partnerServices.findAllById(ids).stream()
				.collect(Collectors.toMap(PartnerService::getServiceId, Function.identity()));

		List<Imported> imported = new ArrayList<>();
		List<Skipped> skipped = new ArrayList<>();
		for (String id : ids) {
			PartnerService s = found.get(id);
			if (s == null) {
				skipped.add(new Skipped(id, "Không có trong bản chụp danh mục"));
			} else if (!s.isPresent()) {
				skipped.add(new Skipped(id, "Đối tác đã gỡ dịch vụ"));
			} else if (!s.isSellable()) {
				skipped.add(new Skipped(id, "Loại \"" + s.getType() + "\" không được phép bán"));
			} else if (!allowDuplicate && packages.existsByPartnerServiceId(id)) {
				skipped.add(new Skipped(id, "Đã nhập trước đó"));
			} else {
				Product product = products.save(new Product(category.getId(), s.getName(), null, Times.now()));
				BigDecimal price = Pricing.sellUnitPrice(s.getRate(), margin);
				ServicePackage p = packages.save(new ServicePackage(product.getId(), s.getName(), s.getServiceId(),
						s.getType(), price, s.getMinQty(), s.getMaxQty(), s.isRefill(), Times.now()));
				imported.add(new Imported(id, product.getId(), p.getId(), price.toPlainString()));
			}
		}
		if (!imported.isEmpty()) {
			audit.record(adminId, "CATALOG_IMPORT", "category", category.getId(), null,
					"margin=" + margin.toPlainString() + ";services="
							+ imported.stream().map(Imported::serviceId).collect(Collectors.joining(",")));
		}
		return new Result(imported, skipped);
	}
}
