package com.viplikesub.partner.snapshot;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Bản chụp một dịch vụ smm17 tại lần tải danh mục thành công gần nhất. */
@Entity
@Table(name = "partner_services")
public class PartnerService {

	/** Loại được phép bán. Package / Special / Special 1 bị khoá. */
	public static final String TYPE_DEFAULT = "Default";
	public static final String TYPE_CUSTOM_COMMENTS = "Custom Comments";

	@Id
	@Column(name = "service_id", length = 32)
	private String serviceId;

	@Column(nullable = false, length = 500)
	private String name;

	@Column(nullable = false, length = 50)
	private String type;

	@Column(nullable = false, length = 255)
	private String category;

	@Column(nullable = false, precision = 18, scale = 6)
	private BigDecimal rate;

	@Column(name = "min_qty", nullable = false)
	private long minQty;

	@Column(name = "max_qty", nullable = false)
	private long maxQty;

	@Column(nullable = false)
	private boolean refill;

	@Column(nullable = false)
	private boolean present;

	@Column(name = "first_seen_at", nullable = false)
	private LocalDateTime firstSeenAt;

	@Column(name = "last_seen_at", nullable = false)
	private LocalDateTime lastSeenAt;

	@Column(name = "updated_at", nullable = false)
	private LocalDateTime updatedAt;

	protected PartnerService() {
	}

	PartnerService(String serviceId, LocalDateTime now) {
		this.serviceId = serviceId;
		this.firstSeenAt = now;
	}

	void apply(String name, String type, String category, BigDecimal rate, long minQty, long maxQty, boolean refill,
			LocalDateTime now) {
		this.name = name;
		this.type = type;
		this.category = category;
		this.rate = rate;
		this.minQty = minQty;
		this.maxQty = maxQty;
		this.refill = refill;
		this.present = true;
		this.lastSeenAt = now;
		this.updatedAt = now;
	}

	void markRemoved(LocalDateTime now) {
		this.present = false;
		this.updatedAt = now;
	}

	public static boolean isSellableType(String type) {
		return TYPE_DEFAULT.equals(type) || TYPE_CUSTOM_COMMENTS.equals(type);
	}

	public boolean isSellable() {
		return isSellableType(type);
	}

	public String getServiceId() {
		return serviceId;
	}

	public String getName() {
		return name;
	}

	public String getType() {
		return type;
	}

	public String getCategory() {
		return category;
	}

	public BigDecimal getRate() {
		return rate;
	}

	public long getMinQty() {
		return minQty;
	}

	public long getMaxQty() {
		return maxQty;
	}

	public boolean isRefill() {
		return refill;
	}

	public boolean isPresent() {
		return present;
	}

	public LocalDateTime getLastSeenAt() {
		return lastSeenAt;
	}
}
