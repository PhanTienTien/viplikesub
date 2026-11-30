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

/** Một lần hoàn tiền. order_id UNIQUE trong DB: mỗi đơn hoàn tối đa 1 lần. */
@Entity
@Table(name = "order_refunds")
public class OrderRefund {

	public enum Kind {
		FULL, PARTIAL
	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "order_id", nullable = false)
	private Long orderId;

	@Column(nullable = false, precision = 18, scale = 2)
	private BigDecimal amount;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private Kind kind;

	@Column(nullable = false, length = 500)
	private String reason;

	@Column(name = "actor_id")
	private Long actorId;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	protected OrderRefund() {
	}

	OrderRefund(Long orderId, BigDecimal amount, Kind kind, String reason, Long actorId, LocalDateTime createdAt) {
		this.orderId = orderId;
		this.amount = amount;
		this.kind = kind;
		this.reason = reason;
		this.actorId = actorId;
		this.createdAt = createdAt;
	}

	public Long getId() {
		return id;
	}

	public Long getOrderId() {
		return orderId;
	}

	public BigDecimal getAmount() {
		return amount;
	}

	public Kind getKind() {
		return kind;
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
