package com.viplikesub.order;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.URISyntaxException;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.viplikesub.catalog.PackageStatus;
import com.viplikesub.catalog.Product;
import com.viplikesub.catalog.ProductRepository;
import com.viplikesub.catalog.ServicePackage;
import com.viplikesub.catalog.ServicePackageRepository;
import com.viplikesub.catalog.WebCategoryRepository;
import com.viplikesub.common.ApiException;
import com.viplikesub.common.Money;
import com.viplikesub.common.Times;
import com.viplikesub.partner.PartnerProperties;
import com.viplikesub.partner.PartnerStatusService;
import com.viplikesub.partner.snapshot.PartnerService;
import com.viplikesub.user.Tier;
import com.viplikesub.user.User;
import com.viplikesub.user.UserRepository;
import com.viplikesub.wallet.TxType;
import com.viplikesub.wallet.WalletService;

/**
 * Đặt đơn. KHÔNG gọi mạng: mọi kiểm tra dùng dữ liệu trong DB; trừ ví + tạo đơn + tạo hàng đợi gửi trong MỘT
 * transaction. Worker gửi sang đối tác sau khi commit.
 */
@Service
public class OrderService {

	/** Câu chung cho khách khi lỗi phía đối tác (không lộ tên đối tác). */
	public static final String MAINTENANCE = "Dịch vụ đang bảo trì, vui lòng thử lại sau";
	static final int MAX_LINK = 500;
	static final int MAX_NOTE = 500;

	private final PartnerProperties partner;
	private final PartnerStatusService partnerStatus;
	private final ServicePackageRepository packages;
	private final ProductRepository products;
	private final WebCategoryRepository categories;
	private final UserRepository users;
	private final WalletService wallet;
	private final OrderRepository orders;
	private final SubmissionRepository submissions;

	public OrderService(PartnerProperties partner, PartnerStatusService partnerStatus, ServicePackageRepository packages,
			ProductRepository products, WebCategoryRepository categories, UserRepository users, WalletService wallet,
			OrderRepository orders, SubmissionRepository submissions) {
		this.partner = partner;
		this.partnerStatus = partnerStatus;
		this.packages = packages;
		this.products = products;
		this.categories = categories;
		this.users = users;
		this.wallet = wallet;
		this.orders = orders;
		this.submissions = submissions;
	}

	public record Quote(ServicePackage pkg, Product product, BigDecimal unitPrice, BigDecimal total) {
	}

	/** Tổng tiền = giá đơn vị × số lượng, làm tròn LÊN 0,01đ. */
	public static BigDecimal total(BigDecimal unitPrice, long quantity) {
		return unitPrice.multiply(BigDecimal.valueOf(quantity)).setScale(Money.AMOUNT_SCALE, RoundingMode.CEILING);
	}

	@Transactional(readOnly = true)
	public Quote quote(Long userId, Long packageId, Long quantity) {
		Tier tier = user(userId).getTier();
		ServicePackage p = sellablePackage(packageId);
		Product product = products.findById(p.getProductId()).orElseThrow();
		long q = requireQuantity(p, quantity);
		BigDecimal unit = p.priceFor(tier);
		return new Quote(p, product, unit, total(unit, q));
	}

	@Transactional
	public Order place(Long userId, Long packageId, String rawLink, Long quantity, String note) {
		// 1. Kiểm tra phía đối tác TRƯỚC khi trừ ví (không gọi mạng).
		if (!partner.usable() || !partnerStatus.acceptsOrders()) {
			throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "maintenance", MAINTENANCE);
		}
		// 2. Kiểm tra dữ liệu.
		String link = requireLink(rawLink);
		String cleanNote = note == null || note.isBlank() ? null : note.trim();
		if (cleanNote != null && cleanNote.length() > MAX_NOTE) {
			throw ApiException.field("note", "Ghi chú tối đa " + MAX_NOTE + " ký tự");
		}
		Quote q = quote(userId, packageId, quantity);

		// 3. Một transaction: tạo đơn → trừ ví (khoá ví, chặn âm) → hàng đợi gửi.
		var now = Times.now();
		Order order = orders.save(new Order(userId, q.pkg().getId(), q.product().getName(), q.pkg().getName(), link,
				quantity, q.unitPrice(), q.total(), cleanNote, now));
		wallet.apply(userId, TxType.ORDER_DEBIT, q.total().negate(), "Đặt đơn #" + order.getId(), userId,
				order.getId(), null);
		submissions.save(new Submission(order.getId(), now));
		return order;
	}

	@Transactional(readOnly = true)
	public Page<Order> mine(Long userId, Pageable pageable) {
		return orders.findByUserId(userId, pageable);
	}

	@Transactional(readOnly = true)
	public Order mineOne(Long userId, Long orderId) {
		return orders.findByIdAndUserId(orderId, userId).orElseThrow(() -> ApiException.notFound("Không tìm thấy đơn"));
	}

	private User user(Long id) {
		return users.findById(id).orElseThrow(() -> ApiException.unauthorized("Phiên đăng nhập không hợp lệ"));
	}

	/** Gói bán được: ACTIVE, loại Default (Custom Comments mở ở CP4), sản phẩm + danh mục đang hiện. */
	private ServicePackage sellablePackage(Long packageId) {
		ServicePackage p = packageId == null ? null : packages.findById(packageId).orElse(null);
		boolean ok = p != null && p.getStatus() == PackageStatus.ACTIVE
				&& PartnerService.TYPE_DEFAULT.equals(p.getPartnerType());
		if (ok) {
			Product product = products.findById(p.getProductId()).orElse(null);
			ok = product != null && product.isVisible()
					&& categories.findById(product.getCategoryId()).map(c -> c.isVisible()).orElse(false);
		}
		if (!ok) {
			throw ApiException.field("packageId", "Gói dịch vụ không khả dụng");
		}
		return p;
	}

	private static long requireQuantity(ServicePackage p, Long quantity) {
		if (quantity == null || quantity < p.getMinQty() || quantity > p.getMaxQty()) {
			throw ApiException.field("quantity", "Số lượng phải từ " + p.getMinQty() + " đến " + p.getMaxQty());
		}
		return quantity;
	}

	static String requireLink(String raw) {
		String link = raw == null ? "" : raw.trim();
		String invalid = "Link phải là địa chỉ http(s) hợp lệ, không có khoảng trắng";
		if (link.isEmpty()) {
			throw ApiException.field("link", "Vui lòng nhập link");
		}
		if (link.length() > MAX_LINK) {
			throw ApiException.field("link", "Link tối đa " + MAX_LINK + " ký tự");
		}
		if (link.chars().anyMatch(Character::isWhitespace)) {
			throw ApiException.field("link", invalid);
		}
		try {
			URI u = new URI(link);
			String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase();
			if (!(scheme.equals("http") || scheme.equals("https")) || u.getHost() == null || u.getHost().isBlank()) {
				throw ApiException.field("link", invalid);
			}
		} catch (URISyntaxException e) {
			throw ApiException.field("link", invalid);
		}
		return link;
	}
}
