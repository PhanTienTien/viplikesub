package com.viplikesub.catalog;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.Map;

import com.viplikesub.user.Tier;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.MapKeyEnumerated;
import jakarta.persistence.Table;

/** Gói bán: gắn đúng 1 dịch vụ smm17, giá THEO ĐƠN VỊ, giá riêng theo cấp khách (không có = giá chung). */
@Entity
@Table(name = "packages")
public class ServicePackage {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "product_id", nullable = false)
	private Long productId;

	@Column(nullable = false, length = 500)
	private String name;

	@Column(name = "partner_service_id", nullable = false, length = 32)
	private String partnerServiceId;

	@Column(name = "partner_type", nullable = false, length = 50)
	private String partnerType;

	@Column(name = "unit_price", nullable = false, precision = 18, scale = 4)
	private BigDecimal unitPrice;

	@Column(name = "min_qty", nullable = false)
	private long minQty;

	@Column(name = "max_qty", nullable = false)
	private long maxQty;

	@Column(name = "refill_enabled", nullable = false)
	private boolean refillEnabled;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private PackageStatus status;

	@Column(name = "stop_reason", length = 500)
	private String stopReason;

	@Column(name = "sort_order", nullable = false)
	private int sortOrder;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	@ElementCollection(fetch = FetchType.EAGER)
	@CollectionTable(name = "package_tier_prices", joinColumns = @JoinColumn(name = "package_id"))
	@MapKeyEnumerated(EnumType.STRING)
	@MapKeyColumn(name = "tier", length = 20)
	@Column(name = "unit_price", nullable = false, precision = 18, scale = 4)
	private Map<Tier, BigDecimal> tierPrices = new EnumMap<>(Tier.class);

	protected ServicePackage() {
	}

	public ServicePackage(Long productId, String name, String partnerServiceId, String partnerType,
			BigDecimal unitPrice, long minQty, long maxQty, boolean refillEnabled, LocalDateTime createdAt) {
		this.productId = productId;
		this.name = name;
		this.partnerServiceId = partnerServiceId;
		this.partnerType = partnerType;
		this.unitPrice = unitPrice;
		this.minQty = minQty;
		this.maxQty = maxQty;
		this.refillEnabled = refillEnabled;
		this.status = PackageStatus.HIDDEN;
		this.createdAt = createdAt;
	}

	/** Giá áp dụng cho một cấp khách. */
	public BigDecimal priceFor(Tier tier) {
		BigDecimal p = tierPrices.get(tier);
		return p != null ? p : unitPrice;
	}

	public BigDecimal lowestPrice() {
		return Pricing.lowest(unitPrice, tierPrices.values());
	}

	/** Hệ thống tự ngừng bán. Không bao giờ tự bật lại; chỉ admin bật lại sau khi kiểm tra. */
	public void stop(String reason) {
		this.status = PackageStatus.STOPPED;
		this.stopReason = reason;
	}

	void setStatus(PackageStatus status) {
		this.status = status;
		this.stopReason = null;
	}

	void update(String name, BigDecimal unitPrice, long minQty, long maxQty, int sortOrder,
			Map<Tier, BigDecimal> tierPrices) {
		this.name = name;
		this.unitPrice = unitPrice;
		this.minQty = minQty;
		this.maxQty = maxQty;
		this.sortOrder = sortOrder;
		this.tierPrices.clear();
		this.tierPrices.putAll(tierPrices);
	}

	public Long getId() {
		return id;
	}

	public Long getProductId() {
		return productId;
	}

	public String getName() {
		return name;
	}

	public String getPartnerServiceId() {
		return partnerServiceId;
	}

	public String getPartnerType() {
		return partnerType;
	}

	public BigDecimal getUnitPrice() {
		return unitPrice;
	}

	public long getMinQty() {
		return minQty;
	}

	public long getMaxQty() {
		return maxQty;
	}

	public boolean isRefillEnabled() {
		return refillEnabled;
	}

	public PackageStatus getStatus() {
		return status;
	}

	public String getStopReason() {
		return stopReason;
	}

	public int getSortOrder() {
		return sortOrder;
	}

	public LocalDateTime getCreatedAt() {
		return createdAt;
	}

	public Map<Tier, BigDecimal> getTierPrices() {
		return Map.copyOf(tierPrices);
	}
}
