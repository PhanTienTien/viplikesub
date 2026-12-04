package com.viplikesub.order;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "orders")
public class Order {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Column(name = "package_id", nullable = false)
	private Long packageId;

	@Column(name = "product_name", nullable = false, length = 500)
	private String productName;

	@Column(name = "package_name", nullable = false, length = 500)
	private String packageName;

	@Column(nullable = false, length = 500)
	private String link;

	@Column(nullable = false)
	private long quantity;

	@Column(name = "unit_price", nullable = false, precision = 18, scale = 4)
	private BigDecimal unitPrice;

	@Column(nullable = false, precision = 18, scale = 2)
	private BigDecimal total;

	/** Chỉ lưu nội bộ. KHÔNG BAO GIỜ gửi sang đối tác. */
	@Column(length = 500)
	private String note;

	/** Bình luận gửi đối tác (chỉ Custom Comments), mỗi dòng 1 bình luận. */
	@Column(columnDefinition = "TEXT")
	private String comments;

	/** SHA-256 của request_id từ API bán lại (unique theo khách); null với đơn đặt trên web. */
	@Column(name = "api_request_hash", length = 64)
	private String apiRequestHash;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private OrderStatus status;

	@Column(name = "partner_charge", precision = 18, scale = 6)
	private BigDecimal partnerCharge;

	@Column(name = "start_count")
	private Long startCount;

	private Long remains;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	@Column(name = "updated_at", nullable = false)
	private LocalDateTime updatedAt;

	protected Order() {
	}

	Order(Long userId, Long packageId, String productName, String packageName, String link, long quantity,
			BigDecimal unitPrice, BigDecimal total, String note, String comments, LocalDateTime now) {
		this.userId = userId;
		this.packageId = packageId;
		this.productName = productName;
		this.packageName = packageName;
		this.link = link;
		this.quantity = quantity;
		this.unitPrice = unitPrice;
		this.total = total;
		this.note = note;
		this.comments = comments;
		this.status = OrderStatus.QUEUED;
		this.createdAt = now;
		this.updatedAt = now;
	}

	void setApiRequestHash(String apiRequestHash) {
		this.apiRequestHash = apiRequestHash;
	}

	void setStatus(OrderStatus status, LocalDateTime now) {
		this.status = status;
		this.updatedAt = now;
	}

	void setProgress(BigDecimal charge, Long startCount, Long remains, LocalDateTime now) {
		if (charge != null) {
			this.partnerCharge = charge;
		}
		if (startCount != null) {
			this.startCount = startCount;
		}
		if (remains != null) {
			this.remains = remains;
		}
		this.updatedAt = now;
	}

	public Long getId() {
		return id;
	}

	public Long getUserId() {
		return userId;
	}

	public Long getPackageId() {
		return packageId;
	}

	public String getProductName() {
		return productName;
	}

	public String getPackageName() {
		return packageName;
	}

	public String getLink() {
		return link;
	}

	/** Khác null = đơn đặt qua API bán lại. */
	public String getApiRequestHash() {
		return apiRequestHash;
	}

	public long getQuantity() {
		return quantity;
	}

	public BigDecimal getUnitPrice() {
		return unitPrice;
	}

	public BigDecimal getTotal() {
		return total;
	}

	public String getNote() {
		return note;
	}

	public String getComments() {
		return comments;
	}

	public OrderStatus getStatus() {
		return status;
	}

	public BigDecimal getPartnerCharge() {
		return partnerCharge;
	}

	public Long getStartCount() {
		return startCount;
	}

	public Long getRemains() {
		return remains;
	}

	public LocalDateTime getCreatedAt() {
		return createdAt;
	}

	public LocalDateTime getUpdatedAt() {
		return updatedAt;
	}
}
