package com.viplikesub.support;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Khách nhờ xem xét một đơn. Không đụng ví, không đổi trạng thái đơn. */
@Entity
@Table(name = "support_requests")
public class SupportRequest {

	public enum State {
		OPEN, RESOLVED
	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "order_id", nullable = false)
	private Long orderId;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private State state;

	@Column(nullable = false, length = 500)
	private String message;

	@Column(length = 500)
	private String reply;

	@Column(name = "resolved_by")
	private Long resolvedBy;

	/** = orderId khi đang mở, null khi đã đóng (unique trong DB). */
	@Column(name = "open_order_id")
	private Long openOrderId;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	@Column(name = "resolved_at")
	private LocalDateTime resolvedAt;

	protected SupportRequest() {
	}

	SupportRequest(Long orderId, Long userId, String message, LocalDateTime now) {
		this.orderId = orderId;
		this.userId = userId;
		this.message = message;
		this.state = State.OPEN;
		this.openOrderId = orderId;
		this.createdAt = now;
	}

	void resolve(Long adminId, String reply, LocalDateTime now) {
		this.state = State.RESOLVED;
		this.reply = reply;
		this.resolvedBy = adminId;
		this.resolvedAt = now;
		this.openOrderId = null;
	}

	public Long getId() {
		return id;
	}

	public Long getOrderId() {
		return orderId;
	}

	public Long getUserId() {
		return userId;
	}

	public State getState() {
		return state;
	}

	public String getMessage() {
		return message;
	}

	public String getReply() {
		return reply;
	}

	public Long getResolvedBy() {
		return resolvedBy;
	}

	public LocalDateTime getCreatedAt() {
		return createdAt;
	}

	public LocalDateTime getResolvedAt() {
		return resolvedAt;
	}
}
