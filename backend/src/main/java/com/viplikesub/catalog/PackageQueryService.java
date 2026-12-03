package com.viplikesub.catalog;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.viplikesub.common.ApiException;
import com.viplikesub.partner.fx.ExchangeRateService;
import com.viplikesub.partner.snapshot.PartnerService;
import com.viplikesub.partner.snapshot.PartnerServiceRepository;
import com.viplikesub.user.Tier;

/** Dữ liệu gói cho màn admin: gói + sản phẩm + danh mục + bản chụp dịch vụ đối tác. */
@Service
public class PackageQueryService {

	private final ServicePackageRepository packages;
	private final ProductRepository products;
	private final WebCategoryRepository categories;
	private final PartnerServiceRepository partnerServices;
	private final ExchangeRateService rates;

	public PackageQueryService(ServicePackageRepository packages, ProductRepository products,
			WebCategoryRepository categories, PartnerServiceRepository partnerServices,
			ExchangeRateService rates) {
		this.rates = rates;
		this.packages = packages;
		this.products = products;
		this.categories = categories;
		this.partnerServices = partnerServices;
	}

	public record PackageView(ServicePackage pkg, Product product, WebCategory category, PartnerService partner,
			BigDecimal costPerUnit, BigDecimal lowestPrice, BigDecimal marginPercent, Map<Tier, BigDecimal> tierPrices) {
	}

	@Transactional(readOnly = true)
	public Page<PackageView> search(PackageStatus status, Long categoryId, String q, Pageable pageable) {
		String like = q == null || q.isBlank() ? null : "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
		Page<ServicePackage> page = packages.search(status, categoryId, like, pageable);
		return toViews(page);
	}

	@Transactional(readOnly = true)
	public PackageView one(Long id) {
		ServicePackage p = packages.findById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy gói"));
		return toViews(new PageImpl<>(List.of(p))).getContent().get(0);
	}

	private Page<PackageView> toViews(Page<ServicePackage> page) {
		Set<Long> productIds = page.getContent().stream().map(ServicePackage::getProductId).collect(Collectors.toSet());
		Set<String> serviceIds = page.getContent().stream().map(ServicePackage::getPartnerServiceId)
				.collect(Collectors.toSet());
		Map<Long, Product> prods = products.findAllById(productIds).stream()
				.collect(Collectors.toMap(Product::getId, Function.identity()));
		Map<Long, WebCategory> cats = categories.findAll().stream()
				.collect(Collectors.toMap(WebCategory::getId, Function.identity()));
		Map<String, PartnerService> svc = partnerServices.findAllById(serviceIds).stream()
				.collect(Collectors.toMap(PartnerService::getServiceId, Function.identity()));
		BigDecimal vndPer = rates.costFactor().orElse(null);
		return page.map(p -> {
			Product pr = prods.get(p.getProductId());
			PartnerService s = svc.get(p.getPartnerServiceId());
			BigDecimal cost = s == null || vndPer == null ? null : Pricing.costPerUnit(s.getRate(), vndPer);
			BigDecimal lowest = p.lowestPrice();
			return new PackageView(p, pr, pr == null ? null : cats.get(pr.getCategoryId()), s, cost, lowest,
					cost == null ? null : Pricing.marginPercent(lowest, cost), p.getTierPrices());
		});
	}
}
