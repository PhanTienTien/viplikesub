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

/** Một dòng sổ cái. Chỉ thêm, không bao giờ sửa / xoá. */
@Entity
@Table(name = "wallet_transactions")
public class WalletTransaction {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private TxType type;

	/** Có dấu: dương = cộng, âm = trừ. */
	@Column(nullable = false, precision = 18, scale = 2)
	private BigDecimal amount;

	@Column(name = "balance_after", nullable = false, precision = 18, scale = 2)
	private BigDecimal balanceAfter;

	@Column(name = "order_id")
	private Long orderId;

	@Column(name = "topup_id")
	private Long topupId;

	@Column(nullable = false, length = 500)
	private String reason;

	@Column(name = "actor_id")
	private Long actorId;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	protected WalletTransaction() {
	}

	WalletTransaction(Long userId, TxType type, BigDecimal amount, BigDecimal balanceAfter, Long orderId, Long topupId,
			String reason, Long actorId, LocalDateTime createdAt) {
		this.userId = userId;
		this.type = type;
		this.amount = amount;
		this.balanceAfter = balanceAfter;
		this.orderId = orderId;
		this.topupId = topupId;
		this.reason = reason;
		this.actorId = actorId;
		this.createdAt = createdAt;
	}

	public Long getId() {
		return id;
	}

	public Long getUserId() {
		return userId;
	}

	public TxType getType() {
		return type;
	}

	public BigDecimal getAmount() {
		return amount;
	}

	public BigDecimal getBalanceAfter() {
		return balanceAfter;
	}

	public Long getOrderId() {
		return orderId;
	}

	public Long getTopupId() {
		return topupId;
	}

	public String getReason() {
		return reason;
	}

	public Long getActorId() {
		return actorId;
	}

	public LocalDateTime getCreatedAt() {
		return createdAt;
	}
}
