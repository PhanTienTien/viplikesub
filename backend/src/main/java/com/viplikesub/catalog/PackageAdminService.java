package com.viplikesub.catalog;

import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.viplikesub.audit.AuditService;
import com.viplikesub.common.ApiException;
import com.viplikesub.partner.fx.ExchangeRateService;
import com.viplikesub.partner.snapshot.PartnerService;
import com.viplikesub.partner.snapshot.PartnerServiceRepository;
import com.viplikesub.user.Tier;

/** Admin sửa gói, giá theo cấp, bật / tắt bán. Mọi thay đổi ghi audit. Không gọi mạng. */
@Service
public class PackageAdminService {

	static final int PRICE_SCALE = 4;

	private final ServicePackageRepository packages;
	private final PartnerServiceRepository partnerServices;
	private final AuditService audit;
	private final ExchangeRateService rates;

	public PackageAdminService(ServicePackageRepository packages, PartnerServiceRepository partnerServices,
			AuditService audit, ExchangeRateService rates) {
		this.rates = rates;
		this.packages = packages;
		this.partnerServices = partnerServices;
		this.audit = audit;
	}

	public record PackageUpdate(String name, BigDecimal unitPrice, long minQty, long maxQty, int sortOrder,
			Map<Tier, BigDecimal> tierPrices) {
	}

	@Transactional
	public ServicePackage update(Long adminId, Long packageId, PackageUpdate u) {
		ServicePackage p = lock(packageId);
		PartnerService s = partnerServices.findById(p.getPartnerServiceId()).orElse(null);

		if (u.name() == null || u.name().isBlank()) {
			throw ApiException.field("name", "Vui lòng nhập tên gói");
		}
		requirePrice("unitPrice", u.unitPrice());
		Map<Tier, BigDecimal> tiers = new EnumMap<>(Tier.class);
		if (u.tierPrices() != null) {
			for (Map.Entry<Tier, BigDecimal> e : u.tierPrices().entrySet()) {
				if (e.getKey() != null && e.getValue() != null) {
					requirePrice("tierPrices." + e.getKey(), e.getValue());
					tiers.put(e.getKey(), e.getValue());
				}
			}
		}
		if (u.minQty() <= 0 || u.maxQty() < u.minQty()) {
			throw ApiException.field("minQty", "Số lượng tối thiểu phải > 0 và không lớn hơn tối đa");
		}
		if (s != null && (u.minQty() < s.getMinQty() || u.maxQty() > s.getMaxQty())) {
			throw ApiException.field("minQty",
					"Số lượng phải nằm trong giới hạn của đối tác: " + s.getMinQty() + "–" + s.getMaxQty());
		}
		BigDecimal lowest = Pricing.lowest(u.unitPrice(), tiers.values());
		if (p.getStatus() == PackageStatus.ACTIVE && s != null
				&& lowest.compareTo(Pricing.costPerUnit(s.getRate(), rates.requireCostFactor())) <= 0) {
			throw ApiException.field("unitPrice", "Giá bán thấp nhất phải lớn hơn giá vốn khi gói đang bán");
		}

		String before = describe(p);
		p.update(u.name().trim(), u.unitPrice(), u.minQty(), u.maxQty(), u.sortOrder(), tiers);
		audit.record(adminId, "PACKAGE_UPDATE", "package", p.getId(), null, "before=" + before + ";after=" + describe(p));
		return p;
	}

	/** Bật bán: chỉ khi dịch vụ còn, đúng loại, có lãi ở mọi cấp, số lượng trong giới hạn đối tác. */
	@Transactional
	public ServicePackage activate(Long adminId, Long packageId) {
		ServicePackage p = lock(packageId);
		if (p.getStatus() == PackageStatus.ACTIVE) {
			throw ApiException.conflict("no_change", "Gói đang bán");
		}
		PartnerService s = partnerServices.findById(p.getPartnerServiceId())
				.orElseThrow(() -> ApiException.badRequest("partner_missing", "Không có dịch vụ đối tác trong bản chụp"));
		if (!s.isPresent()) {
			throw ApiException.badRequest("partner_removed", "Đối tác đã gỡ dịch vụ này");
		}
		if (!s.isSellable()) {
			throw ApiException.badRequest("partner_type", "Loại dịch vụ \"" + s.getType() + "\" không được phép bán");
		}
		BigDecimal cost = Pricing.costPerUnit(s.getRate(), rates.requireCostFactor());
		if (p.lowestPrice().compareTo(cost) <= 0) {
			throw ApiException.badRequest("no_margin", "Giá bán thấp nhất (" + p.lowestPrice().stripTrailingZeros()
					.toPlainString() + "đ) phải lớn hơn giá vốn (" + cost.stripTrailingZeros().toPlainString() + "đ)");
		}
		if (p.getMinQty() < s.getMinQty() || p.getMaxQty() > s.getMaxQty()) {
			throw ApiException.badRequest("qty_out_of_range",
					"Số lượng của gói phải nằm trong giới hạn đối tác " + s.getMinQty() + "–" + s.getMaxQty());
		}
		PackageStatus from = p.getStatus();
		p.setStatus(PackageStatus.ACTIVE);
		audit.record(adminId, "PACKAGE_ACTIVATE", "package", p.getId(), null, "from=" + from);
		return p;
	}

	@Transactional
	public ServicePackage hide(Long adminId, Long packageId) {
		ServicePackage p = lock(packageId);
		if (p.getStatus() == PackageStatus.HIDDEN) {
			throw ApiException.conflict("no_change", "Gói đang ẩn");
		}
		PackageStatus from = p.getStatus();
		p.setStatus(PackageStatus.HIDDEN);
		audit.record(adminId, "PACKAGE_HIDE", "package", p.getId(), null, "from=" + from);
		return p;
	}

	private ServicePackage lock(Long id) {
		return packages.lockById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy gói"));
	}

	private static void requirePrice(String field, BigDecimal price) {
		if (price == null || price.signum() <= 0) {
			throw ApiException.field(field, "Giá phải lớn hơn 0");
		}
		if (price.stripTrailingZeros().scale() > PRICE_SCALE) {
			throw ApiException.field(field, "Giá tối đa " + PRICE_SCALE + " số lẻ");
		}
	}

	private static String describe(ServicePackage p) {
		return "{name=" + p.getName() + ",price=" + p.getUnitPrice().toPlainString() + ",min=" + p.getMinQty()
				+ ",max=" + p.getMaxQty() + ",tiers=" + p.getTierPrices() + "}";
	}
}
