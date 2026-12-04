package com.viplikesub.alert;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Cảnh báo cho admin. sent_at = null nghĩa là chưa gửi Telegram (gửi ở CP5). */
@Entity
@Table(name = "alerts")
public class Alert {

	/**
	 * Tin "đơn mới" cho admin: mức INFO nhưng VẪN gửi Telegram (các INFO khác chỉ xem trên web).
	 */
	public static final String ORDER_NEW = "order_new";

	public enum Level {
		INFO, WARN, CRITICAL
	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private Level level;

	@Column(nullable = false, length = 50)
	private String code;

	@Column(nullable = false, length = 1000)
	private String message;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	@Column(name = "sent_at")
	private LocalDateTime sentAt;

	@Column(name = "send_attempts", nullable = false)
	private int sendAttempts;

	@Column(name = "send_error", length = 500)
	private String sendError;

	@Column(nullable = false)
	private boolean skipped;

	protected Alert() {
	}

	void markSent(LocalDateTime at) {
		this.sentAt = at;
		this.sendError = null;
	}

	/** @return số lần đã thử gửi. */
	int markFailed(String error) {
		this.sendAttempts++;
		this.sendError = error == null ? null : error.length() > 500 ? error.substring(0, 499) + "…" : error;
		return sendAttempts;
	}

	/** Telegram báo gửi quá nhanh (HTTP 429): ghi lỗi nhưng KHÔNG tính là một lần thử. */
	void noteRateLimited(String error) {
		this.sendError = error == null ? null : error.length() > 500 ? error.substring(0, 499) + "…" : error;
	}

	void markSkipped() {
		this.skipped = true;
	}

	public int getSendAttempts() {
		return sendAttempts;
	}

	public String getSendError() {
		return sendError;
	}

	public boolean isSkipped() {
		return skipped;
	}

	Alert(Level level, String code, String message, LocalDateTime createdAt) {
		this.level = level;
		this.code = code;
		this.message = message;
		this.createdAt = createdAt;
	}

	public Long getId() {
		return id;
	}

	public Level getLevel() {
		return level;
	}

	public String getCode() {
		return code;
	}

	public String getMessage() {
		return message;
	}

	public LocalDateTime getCreatedAt() {
		return createdAt;
	}

	public LocalDateTime getSentAt() {
		return sentAt;
	}
}
