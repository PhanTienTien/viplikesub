package com.viplikesub.admin;

import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.viplikesub.auth.AuthUser;
import com.viplikesub.catalog.CatalogAdminService;
import com.viplikesub.catalog.PackageAdminService;
import com.viplikesub.catalog.PackageQueryService;
import com.viplikesub.catalog.PackageQueryService.PackageView;
import com.viplikesub.catalog.PackageStatus;
import com.viplikesub.catalog.WebCategory;
import com.viplikesub.common.PageResponse;
import com.viplikesub.user.Tier;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@RestController
@RequestMapping("/api/admin/catalog")
public class AdminCatalogController {

	private final CatalogAdminService catalog;
	private final PackageAdminService packages;
	private final PackageQueryService query;

	public AdminCatalogController(CatalogAdminService catalog, PackageAdminService packages, PackageQueryService query) {
		this.catalog = catalog;
		this.packages = packages;
		this.query = query;
	}

	// ---- Danh mục web ----

	public record CategoryRequest(
			@NotBlank(message = "Vui lòng nhập nền tảng") @Size(max = 50, message = "Quá dài") String platform,
			@NotBlank(message = "Vui lòng nhập tên danh mục") @Size(max = 200, message = "Quá dài") String name,
			Integer sortOrder, Boolean visible) {
		int sort() {
			return sortOrder == null ? 0 : sortOrder;
		}

		boolean isVisible() {
			return visible == null || visible;
		}
	}

	public record CategoryResponse(Long id, String platform, String name, int sortOrder, boolean visible) {
		static CategoryResponse of(WebCategory c) {
			return new CategoryResponse(c.getId(), c.getPlatform(), c.getName(), c.getSortOrder(), c.isVisible());
		}
	}

	@GetMapping("/categories")
	public List<CategoryResponse> categories() {
		return catalog.categories().stream().map(CategoryResponse::of).toList();
	}

	@PostMapping("/categories")
	@ResponseStatus(HttpStatus.CREATED)
	public CategoryResponse createCategory(@AuthenticationPrincipal AuthUser me,
			@Valid @RequestBody CategoryRequest req) {
		return CategoryResponse.of(catalog.createCategory(me.id(), req.platform(), req.name(), req.sort(),
				req.isVisible()));
	}

	@PutMapping("/categories/{id}")
	public CategoryResponse updateCategory(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
			@Valid @RequestBody CategoryRequest req) {
		return CategoryResponse.of(catalog.updateCategory(me.id(), id, req.platform(), req.name(), req.sort(),
				req.isVisible()));
	}

	@DeleteMapping("/categories/{id}")
	public void deleteCategory(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
		catalog.deleteCategory(me.id(), id);
	}

	// ---- Gói + sản phẩm ----

	public record PackageResponse(Long id, String name, PackageStatus status, String stopReason, String unitPrice,
			Map<Tier, String> tierPrices, String lowestPrice, String costPerUnit, String marginPercent, long minQty,
			long maxQty, boolean refillEnabled, int sortOrder, String partnerServiceId, String partnerType,
			String partnerName, String partnerRate, Boolean partnerPresent, Long partnerMin, Long partnerMax,
			Long productId, String productName, String productDescription, boolean productVisible, Long categoryId,
			String categoryName, String platform) {

		static PackageResponse of(PackageView v) {
			var p = v.pkg();
			var s = v.partner();
			Map<Tier, String> tiers = new EnumMap<>(Tier.class);
			v.tierPrices().forEach((k, val) -> tiers.put(k, plain(val)));
			return new PackageResponse(p.getId(), p.getName(), p.getStatus(), p.getStopReason(),
					plain(p.getUnitPrice()), tiers, plain(v.lowestPrice()), plain(v.costPerUnit()),
					plain(v.marginPercent()), p.getMinQty(), p.getMaxQty(), p.isRefillEnabled(), p.getSortOrder(),
					p.getPartnerServiceId(), p.getPartnerType(), s == null ? null : s.getName(),
					s == null ? null : plain(s.getRate()), s == null ? null : s.isPresent(),
					s == null ? null : s.getMinQty(), s == null ? null : s.getMaxQty(),
					v.product() == null ? null : v.product().getId(),
					v.product() == null ? null : v.product().getName(),
					v.product() == null ? null : v.product().getDescription(),
					v.product() != null && v.product().isVisible(),
					v.category() == null ? null : v.category().getId(),
					v.category() == null ? null : v.category().getName(),
					v.category() == null ? null : v.category().getPlatform());
		}

		private static String plain(BigDecimal v) {
			return v == null ? null : v.stripTrailingZeros().toPlainString();
		}
	}

	public record PackageRequest(@NotBlank(message = "Vui lòng nhập tên gói") @Size(max = 500) String name,
			@NotNull(message = "Vui lòng nhập giá") BigDecimal unitPrice,
			@NotNull(message = "Vui lòng nhập số lượng tối thiểu") @Min(value = 1, message = "Tối thiểu phải > 0") Long minQty,
			@NotNull(message = "Vui lòng nhập số lượng tối đa") Long maxQty, Integer sortOrder,
			Map<Tier, BigDecimal> tierPrices) {
	}

	public record ProductRequest(@NotNull(message = "Chọn danh mục") Long categoryId,
			@NotBlank(message = "Vui lòng nhập tên sản phẩm") @Size(max = 500) String name,
			@Size(max = 2000, message = "Mô tả quá dài") String description, Boolean visible) {
	}

	@GetMapping("/packages")
	public PageResponse<PackageResponse> packages(@RequestParam(required = false) PackageStatus status,
			@RequestParam(required = false) Long categoryId, @RequestParam(required = false) String q,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(query.search(status, categoryId, q,
				PageResponse.request(page, size, Sort.by(Sort.Direction.DESC, "id"))), PackageResponse::of);
	}

	@GetMapping("/packages/{id}")
	public PackageResponse onePackage(@PathVariable Long id) {
		return PackageResponse.of(query.one(id));
	}

	@PutMapping("/packages/{id}")
	public PackageResponse updatePackage(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
			@Valid @RequestBody PackageRequest req) {
		packages.update(me.id(), id, new PackageAdminService.PackageUpdate(req.name(), req.unitPrice(), req.minQty(),
				req.maxQty(), req.sortOrder() == null ? 0 : req.sortOrder(), req.tierPrices()));
		return PackageResponse.of(query.one(id));
	}

	@PostMapping("/packages/{id}/activate")
	public PackageResponse activate(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
		packages.activate(me.id(), id);
		return PackageResponse.of(query.one(id));
	}

	@PostMapping("/packages/{id}/hide")
	public PackageResponse hide(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
		packages.hide(me.id(), id);
		return PackageResponse.of(query.one(id));
	}

	@PutMapping("/products/{id}")
	public void updateProduct(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
			@Valid @RequestBody ProductRequest req) {
		catalog.updateProduct(me.id(), id, req.categoryId(), req.name(), req.description(),
				req.visible() == null || req.visible());
	}
}
