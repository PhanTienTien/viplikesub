package com.viplikesub.catalog;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.viplikesub.audit.AuditService;
import com.viplikesub.common.ApiException;

/** Danh mục web và thông tin sản phẩm. */
@Service
public class CatalogAdminService {

	private final WebCategoryRepository categories;
	private final ProductRepository products;
	private final AuditService audit;

	public CatalogAdminService(WebCategoryRepository categories, ProductRepository products, AuditService audit) {
		this.categories = categories;
		this.products = products;
		this.audit = audit;
	}

	@Transactional(readOnly = true)
	public List<WebCategory> categories() {
		return categories.findAllByOrderBySortOrderAscIdAsc();
	}

	@Transactional
	public WebCategory createCategory(Long adminId, String platform, String name, int sortOrder, boolean visible) {
		WebCategory c = categories.save(new WebCategory(platform.trim(), name.trim(), sortOrder, visible));
		audit.record(adminId, "CATEGORY_CREATE", "category", c.getId(), null, platform + "/" + name);
		return c;
	}

	@Transactional
	public WebCategory updateCategory(Long adminId, Long id, String platform, String name, int sortOrder,
			boolean visible) {
		WebCategory c = categories.findById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy danh mục"));
		c.update(platform.trim(), name.trim(), sortOrder, visible);
		audit.record(adminId, "CATEGORY_UPDATE", "category", id, null, platform + "/" + name + ";visible=" + visible);
		return c;
	}

	@Transactional
	public void deleteCategory(Long adminId, Long id) {
		WebCategory c = categories.findById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy danh mục"));
		if (products.existsByCategoryId(id)) {
			throw ApiException.conflict("category_in_use", "Danh mục đang có sản phẩm, hãy chuyển sản phẩm đi trước");
		}
		categories.delete(c);
		audit.record(adminId, "CATEGORY_DELETE", "category", id, null, c.getPlatform() + "/" + c.getName());
	}

	@Transactional
	public Product updateProduct(Long adminId, Long id, Long categoryId, String name, String description,
			boolean visible) {
		Product p = products.findById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy sản phẩm"));
		if (!categories.existsById(categoryId)) {
			throw ApiException.field("categoryId", "Danh mục không tồn tại");
		}
		String desc = description == null || description.isBlank() ? null : description.trim();
		p.update(categoryId, name.trim(), desc, visible);
		audit.record(adminId, "PRODUCT_UPDATE", "product", id, null,
				"category=" + categoryId + ";name=" + name + ";visible=" + visible);
		return p;
	}
}
