package com.viplikesub.wallet;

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
@Table(name = "topup_requests")
public class TopupRequest {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Column(nullable = false, length = 16)
	private String code;

	@Column(nullable = false, precision = 18, scale = 2)
	private BigDecimal amount;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private TopupStatus status;

	@Column(length = 500)
	private String note;

	@Column(name = "reviewed_by")
	private Long reviewedBy;

	@Column(name = "reviewed_at")
	private LocalDateTime reviewedAt;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	@Column(name = "sender_name", length = 100)
	private String senderName;

	@Column(name = "sender_bank", length = 100)
	private String senderBank;

	protected TopupRequest() {
	}

	TopupRequest(Long userId, String code, BigDecimal amount, String senderName, String senderBank,
			LocalDateTime createdAt) {
		this.userId = userId;
		this.senderName = senderName;
		this.senderBank = senderBank;
		this.code = code;
		this.amount = amount;
		this.status = TopupStatus.PENDING;
		this.createdAt = createdAt;
	}

	public Long getId() {
		return id;
	}

	public Long getUserId() {
		return userId;
	}

	public String getCode() {
		return code;
	}

	public BigDecimal getAmount() {
		return amount;
	}

	public TopupStatus getStatus() {
		return status;
	}

	public String getNote() {
		return note;
	}

	public Long getReviewedBy() {
		return reviewedBy;
	}

	public LocalDateTime getReviewedAt() {
		return reviewedAt;
	}

	public LocalDateTime getCreatedAt() {
		return createdAt;
	}

	public String getSenderName() {
		return senderName;
	}

	public String getSenderBank() {
		return senderBank;
	}
}
