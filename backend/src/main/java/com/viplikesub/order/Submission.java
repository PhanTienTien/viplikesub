package com.viplikesub.order;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Hàng đợi gửi đơn sang smm17 (một dòng mỗi đơn). */
@Entity
@Table(name = "partner_submissions")
public class Submission {

	public static final int DEFAULT_MAX_ATTEMPTS = 5;
	static final int MAX_ERROR = 1000;
	static final int MAX_PARTNER_STATUS = 100;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "order_id", nullable = false)
	private Long orderId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private SubmissionState state;

	@Column(nullable = false)
	private int attempts;

	@Column(name = "max_attempts", nullable = false)
	private int maxAttempts;

	@Column(name = "lease_owner", length = 64)
	private String leaseOwner;

	@Column(name = "lease_until")
	private LocalDateTime leaseUntil;

	@Column(name = "next_attempt_at")
	private LocalDateTime nextAttemptAt;

	@Column(name = "partner_order_id", length = 64)
	private String partnerOrderId;

	@Column(name = "last_error", length = MAX_ERROR)
	private String lastError;

	@Column(name = "sync_failures", nullable = false)
	private int syncFailures;

	@Column(name = "last_synced_at")
	private LocalDateTime lastSyncedAt;

	/** Trạng thái gốc đối tác trả về lần gần nhất (chỉ admin xem; không dùng để quyết định gì). */
	@Column(name = "partner_status", length = MAX_PARTNER_STATUS)
	private String partnerStatus;

	@Column(name = "partner_status_at")
	private LocalDateTime partnerStatusAt;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	@Column(name = "updated_at", nullable = false)
	private LocalDateTime updatedAt;

	protected Submission() {
	}

	Submission(Long orderId, LocalDateTime now) {
		this.orderId = orderId;
		this.state = SubmissionState.QUEUED;
		this.maxAttempts = DEFAULT_MAX_ATTEMPTS;
		this.createdAt = now;
		this.updatedAt = now;
	}

	void sent(String partnerOrderId, LocalDateTime now) {
		this.state = SubmissionState.SENT;
		this.partnerOrderId = partnerOrderId;
		this.syncFailures = 0;
		releaseLease(now);
	}

	void rejected(String error, LocalDateTime now) {
		this.state = SubmissionState.REJECTED;
		this.lastError = trim(error);
		releaseLease(now);
	}

	void retryAt(LocalDateTime at, String error, LocalDateTime now) {
		this.state = SubmissionState.RETRY_WAIT;
		this.nextAttemptAt = at;
		this.lastError = trim(error);
		releaseLease(now);
	}

	void unknown(String error, LocalDateTime now) {
		this.state = SubmissionState.UNKNOWN;
		this.lastError = trim(error);
		releaseLease(now);
	}

	/** Admin cấp thêm ĐÚNG 1 lượt gửi. */
	void grantOneMoreAttempt(LocalDateTime now) {
		this.state = SubmissionState.QUEUED;
		this.maxAttempts = this.attempts + 1;
		this.nextAttemptAt = null;
		this.updatedAt = now;
	}

	void attach(String partnerOrderId, LocalDateTime now) {
		this.partnerOrderId = partnerOrderId;
		this.state = SubmissionState.SENT;
		this.syncFailures = 0;
		this.updatedAt = now;
	}

	void partnerReported(String status, LocalDateTime now) {
		this.partnerStatus = status.length() > MAX_PARTNER_STATUS ? status.substring(0, MAX_PARTNER_STATUS) : status;
		this.partnerStatusAt = now;
	}

	void syncOk(LocalDateTime now) {
		this.syncFailures = 0;
		this.lastSyncedAt = now;
		this.updatedAt = now;
	}

	int syncFailed(String error, LocalDateTime now) {
		this.syncFailures++;
		this.lastError = trim(error);
		this.lastSyncedAt = now;
		this.updatedAt = now;
		return syncFailures;
	}

	void note(String error, LocalDateTime now) {
		this.lastError = trim(error);
		this.updatedAt = now;
	}

	private void releaseLease(LocalDateTime now) {
		this.leaseOwner = null;
		this.leaseUntil = null;
		this.updatedAt = now;
	}

	private static String trim(String s) {
		if (s == null) {
			return null;
		}
		return s.length() > MAX_ERROR ? s.substring(0, MAX_ERROR - 1) + "…" : s;
	}

	public Long getId() {
		return id;
	}

	public Long getOrderId() {
		return orderId;
	}

	public SubmissionState getState() {
		return state;
	}

	public int getAttempts() {
		return attempts;
	}

	public int getMaxAttempts() {
		return maxAttempts;
	}

	public String getLeaseOwner() {
		return leaseOwner;
	}

	public LocalDateTime getLeaseUntil() {
		return leaseUntil;
	}

	public LocalDateTime getNextAttemptAt() {
		return nextAttemptAt;
	}

	public String getPartnerOrderId() {
		return partnerOrderId;
	}

	public String getLastError() {
		return lastError;
	}

	public int getSyncFailures() {
		return syncFailures;
	}

	public String getPartnerStatus() {
		return partnerStatus;
	}

	public LocalDateTime getPartnerStatusAt() {
		return partnerStatusAt;
	}

	public LocalDateTime getLastSyncedAt() {
		return lastSyncedAt;
	}
}
