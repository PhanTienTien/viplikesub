package com.viplikesub.catalog;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.viplikesub.common.Money;
import com.viplikesub.partner.snapshot.PartnerService;
import com.viplikesub.user.Tier;

/**
 * Danh mục cho khách: chỉ gói ACTIVE loại Default / Custom Comments, sản phẩm + danh mục đang hiện, giá theo cấp của khách. KHÔNG trả mã /
 * tên / giá vốn đối tác.
 */
@Service
public class CustomerCatalogService {

	private final ServicePackageRepository packages;
	private final ProductRepository products;
	private final WebCategoryRepository categories;

	public CustomerCatalogService(ServicePackageRepository packages, ProductRepository products,
			WebCategoryRepository categories) {
		this.packages = packages;
		this.products = products;
		this.categories = categories;
	}

	public record PackageItem(Long id, String name, String unitPrice, long minQty, long maxQty, boolean refill,
			boolean customComments) {
	}

	public record ProductItem(Long id, String name, String description, List<PackageItem> packages) {
	}

	public record CategoryItem(Long id, String platform, String name, List<ProductItem> products) {
	}

	@Transactional(readOnly = true)
	public List<CategoryItem> list(Tier tier) {
		List<ServicePackage> active = packages.findByStatus(PackageStatus.ACTIVE).stream()
				.filter(p -> PartnerService.isSellableType(p.getPartnerType()))
				.sorted(Comparator.comparingInt(ServicePackage::getSortOrder).thenComparing(ServicePackage::getId))
				.toList();
		Map<Long, Product> prods = products.findAllById(active.stream().map(ServicePackage::getProductId).toList())
				.stream().filter(Product::isVisible).collect(Collectors.toMap(Product::getId, Function.identity()));

		Map<Long, List<PackageItem>> byProduct = new LinkedHashMap<>();
		for (ServicePackage p : active) {
			if (prods.containsKey(p.getProductId())) {
				byProduct.computeIfAbsent(p.getProductId(), k -> new ArrayList<>()).add(new PackageItem(p.getId(),
						p.getName(), Money.unit(p.priceFor(tier)), p.getMinQty(), p.getMaxQty(), p.isRefillEnabled(),
						PartnerService.TYPE_CUSTOM_COMMENTS.equals(p.getPartnerType())));
			}
		}

		List<CategoryItem> out = new ArrayList<>();
		for (WebCategory c : categories.findAllByOrderBySortOrderAscIdAsc()) {
			if (!c.isVisible()) {
				continue;
			}
			List<ProductItem> items = byProduct.entrySet().stream()
					.filter(e -> prods.get(e.getKey()).getCategoryId().equals(c.getId()))
					.map(e -> {
						Product pr = prods.get(e.getKey());
						return new ProductItem(pr.getId(), pr.getName(), pr.getDescription(), e.getValue());
					}).toList();
			if (!items.isEmpty()) {
				out.add(new CategoryItem(c.getId(), c.getPlatform(), c.getName(), items));
			}
		}
		return out;
	}
}
