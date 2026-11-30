package com.viplikesub.refill;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Một lần khách yêu cầu bảo hành. Không bao giờ đụng ví. */
@Entity
@Table(name = "refill_requests")
public class RefillRequest {

	public enum State {
		/** Đã ghi nhận, đang gọi đối tác. */
		REQUESTED,
		/** Đối tác nhận bảo hành và trả mã. */
		SUBMITTED,
		/** Đối tác từ chối rõ ràng ({"error"}). */
		REJECTED,
		/** Không gọi được / phản hồi không rõ. Khách thử lại được sau thời gian chờ ngắn. */
		FAILED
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

	@Column(name = "partner_refill_id", length = 64)
	private String partnerRefillId;

	@Column(name = "partner_status", length = 100)
	private String partnerStatus;

	@Column(length = 1000)
	private String error;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	@Column(name = "updated_at", nullable = false)
	private LocalDateTime updatedAt;

	@Column(name = "last_synced_at")
	private LocalDateTime lastSyncedAt;

	protected RefillRequest() {
	}

	RefillRequest(Long orderId, Long userId, LocalDateTime now) {
		this.orderId = orderId;
		this.userId = userId;
		this.state = State.REQUESTED;
		this.createdAt = now;
		this.updatedAt = now;
	}

	void submitted(String refillId, LocalDateTime now) {
		this.state = State.SUBMITTED;
		this.partnerRefillId = refillId;
		this.updatedAt = now;
	}

	void rejected(String error, LocalDateTime now) {
		this.state = State.REJECTED;
		this.error = trim(error);
		this.updatedAt = now;
	}

	void failed(String error, LocalDateTime now) {
		this.state = State.FAILED;
		this.error = trim(error);
		this.updatedAt = now;
	}

	void synced(String partnerStatus, LocalDateTime now) {
		if (partnerStatus != null) {
			this.partnerStatus = partnerStatus;
		}
		this.lastSyncedAt = now;
		this.updatedAt = now;
	}

	private static String trim(String s) {
		return s == null ? null : s.length() > 1000 ? s.substring(0, 999) + "…" : s;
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

	public String getPartnerRefillId() {
		return partnerRefillId;
	}

	public String getPartnerStatus() {
		return partnerStatus;
	}

	public String getError() {
		return error;
	}

	public LocalDateTime getCreatedAt() {
		return createdAt;
	}

	public LocalDateTime getLastSyncedAt() {
		return lastSyncedAt;
	}
}
