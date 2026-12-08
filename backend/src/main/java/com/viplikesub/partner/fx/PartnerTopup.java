package com.viplikesub.partner.fx;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Một lần admin nạp tiền vào smm17. Chỉ thêm, không sửa, không xoá. */
@Entity
@Table(name = "partner_topups")
public class PartnerTopup {

	static final int NOTE_MAX = 500;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "vnd_amount", nullable = false, precision = 18, scale = 2, updatable = false)
	private BigDecimal vndAmount;

	@Column(name = "usd_amount", nullable = false, precision = 18, scale = 6, updatable = false)
	private BigDecimal usdAmount;

	/** 1 USD = ? đ của lần nạp này (VNĐ / USD, làm tròn LÊN 0,01đ). */
	@Column(nullable = false, precision = 18, scale = 2, updatable = false)
	private BigDecimal rate;

	@Column(nullable = false, length = NOTE_MAX, updatable = false)
	private String note;

	@Column(name = "created_by", nullable = false, updatable = false)
	private Long createdBy;

	@Column(name = "created_at", nullable = false, updatable = false)
	private LocalDateTime createdAt;

	protected PartnerTopup() {
	}

	PartnerTopup(BigDecimal vndAmount, BigDecimal usdAmount, BigDecimal rate, String note, Long createdBy,
			LocalDateTime createdAt) {
		this.vndAmount = vndAmount;
		this.usdAmount = usdAmount;
		this.rate = rate;
		this.note = note;
		this.createdBy = createdBy;
		this.createdAt = createdAt;
	}

	public Long getId() {
		return id;
	}

	public BigDecimal getVndAmount() {
		return vndAmount;
	}

	public BigDecimal getUsdAmount() {
		return usdAmount;
	}

	public BigDecimal getRate() {
		return rate;
	}

	public String getNote() {
		return note;
	}

	public Long getCreatedBy() {
		return createdBy;
	}

	public LocalDateTime getCreatedAt() {
		return createdAt;
	}
}
