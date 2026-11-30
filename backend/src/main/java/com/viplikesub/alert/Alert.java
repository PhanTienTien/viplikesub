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

	protected Alert() {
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
