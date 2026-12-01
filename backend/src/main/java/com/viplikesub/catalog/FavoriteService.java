package com.viplikesub.catalog;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.viplikesub.common.ApiException;
import com.viplikesub.common.Times;
import com.viplikesub.partner.snapshot.PartnerService;
import com.viplikesub.settings.SiteSettingsService;
import com.viplikesub.settings.SiteSettingsService.FavoriteRule;
import com.viplikesub.wallet.WalletService;

/**
 * Gói yêu thích của khách. Chỉ đánh sao được gói khách đang thấy (đang bán, loại được phép, sản phẩm + danh mục đang
 * hiện). Gói ngừng bán sau đó vẫn giữ trong danh sách, trang khách tự ẩn vì không còn trong danh mục.
 * <p>
 * Số gói tối đa tính theo số dư ví: gói miễn phí (mặc định 3) + làm_tròn_xuống(số dư / số tiền mỗi gói, mặc định
 * 50.000đ), trần 500 (xem Cài đặt).
 * Số dư giảm xuống dưới số gói đang có thì GIỮ các gói cũ, chỉ chặn thêm gói mới.
 */
@Service
public class FavoriteService {

	private final JdbcTemplate jdbc;
	private final ServicePackageRepository packages;
	private final ProductRepository products;
	private final WebCategoryRepository categories;
	private final WalletService wallets;
	private final SiteSettingsService site;

	public FavoriteService(JdbcTemplate jdbc, ServicePackageRepository packages, ProductRepository products,
			WebCategoryRepository categories, WalletService wallets, SiteSettingsService site) {
		this.jdbc = jdbc;
		this.packages = packages;
		this.products = products;
		this.categories = categories;
		this.wallets = wallets;
		this.site = site;
	}

	/** Danh sách + giới hạn hiện tại + cách tính (để trang khách giải thích). */
	public record View(List<Long> packageIds, int limit, String amountPerSlot, int freeSlots) {
	}

	@Transactional(readOnly = true)
	public View view(Long userId) {
		FavoriteRule rule = site.favoriteRule();
		return new View(list(userId), limit(rule, balanceOf(userId)), rule.amountPerSlot().toPlainString(),
				rule.freeSlots());
	}

	@Transactional(readOnly = true)
	public List<Long> list(Long userId) {
		return jdbc.queryForList(
				"SELECT package_id FROM favorite_packages WHERE user_id = ? ORDER BY created_at, package_id", Long.class,
				userId);
	}

	/** free + làm_tròn_xuống(số dư / số tiền mỗi gói), không âm, tối đa trần. */
	static int limit(FavoriteRule rule, BigDecimal balance) {
		BigDecimal earned = balance.signum() <= 0 ? BigDecimal.ZERO
				: balance.divide(rule.amountPerSlot(), 0, RoundingMode.FLOOR);
		long total = rule.freeSlots() + Math.min(earned.longValue(), SiteSettingsService.FAVORITE_HARD_CAP);
		return (int) Math.min(total, SiteSettingsService.FAVORITE_HARD_CAP);
	}

	/** 50000 → "50.000đ" (số nguyên, dấu chấm hàng nghìn). */
	static String vnd(BigDecimal amount) {
		return String.format(java.util.Locale.ROOT, "%,d", amount.setScale(0, RoundingMode.FLOOR).longValueExact())
				.replace(',', '.') + "đ";
	}

	private BigDecimal balanceOf(Long userId) {
		try {
			return wallets.balance(userId);
		} catch (ApiException e) {
			return BigDecimal.ZERO; // tài khoản chưa có ví
		}
	}

	/** Thêm; gọi lại với gói đã có thì không đổi gì. */
	@Transactional
	public void add(Long userId, Long packageId) {
		requireVisible(packageId);
		if (exists(userId, packageId)) {
			return;
		}
		Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM favorite_packages WHERE user_id = ?", Integer.class,
				userId);
		FavoriteRule rule = site.favoriteRule();
		int max = limit(rule, balanceOf(userId));
		if (count != null && count >= max) {
			throw ApiException.badRequest("favorites_full", max == 0
					? "Số dư ví chưa đủ để yêu thích gói. Mỗi " + vnd(rule.amountPerSlot()) + " trong ví được thêm 1 gói"
					: "Số dư ví hiện cho phép tối đa " + max + " gói yêu thích. Mỗi " + vnd(rule.amountPerSlot())
							+ " trong ví được thêm 1 gói");
		}
		try {
			jdbc.update("INSERT INTO favorite_packages (user_id, package_id, created_at) VALUES (?, ?, ?)", userId,
					packageId, Times.now());
		} catch (DuplicateKeyException e) {
			// Hai yêu cầu cùng lúc: khoá chính đã giữ đúng 1 dòng.
		}
	}

	/** Bỏ; gói không có trong danh sách thì không đổi gì. */
	@Transactional
	public void remove(Long userId, Long packageId) {
		jdbc.update("DELETE FROM favorite_packages WHERE user_id = ? AND package_id = ?", userId, packageId);
	}

	private boolean exists(Long userId, Long packageId) {
		Integer n = jdbc.queryForObject(
				"SELECT COUNT(*) FROM favorite_packages WHERE user_id = ? AND package_id = ?", Integer.class, userId,
				packageId);
		return n != null && n > 0;
	}

	private void requireVisible(Long packageId) {
		ServicePackage p = packages.findById(packageId).orElse(null);
		boolean visible = p != null && p.getStatus() == PackageStatus.ACTIVE
				&& PartnerService.isSellableType(p.getPartnerType())
				&& products.findById(p.getProductId())
						.filter(Product::isVisible)
						.flatMap(pr -> categories.findById(pr.getCategoryId()))
						.filter(WebCategory::isVisible)
						.isPresent();
		if (!visible) {
			throw ApiException.notFound("Gói không tồn tại hoặc đã ngừng bán");
		}
	}
}
