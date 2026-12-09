package com.viplikesub.auth;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Một lần đăng nhập thành công, đăng ký hoặc truy cập. Không chứa mật khẩu / token. */
@Entity
@Table(name = "login_history")
public class LoginHistory {

	/** ACCESS: đang dùng phiên đăng nhập sẵn có, ghi khi qua 4 giờ hoặc đổi IP / thiết bị. */
	public enum Kind {
		LOGIN, REGISTER, ACCESS
	}

	static final int IP_MAX = 45;
	static final int UA_MAX = 255;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private Kind kind;

	@Column(length = IP_MAX)
	private String ip;

	@Column(nullable = false, length = 100)
	private String device;

	@Column(name = "user_agent", length = UA_MAX)
	private String userAgent;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	protected LoginHistory() {
	}

	LoginHistory(Long userId, Kind kind, String ip, String device, String userAgent, LocalDateTime createdAt) {
		this.userId = userId;
		this.kind = kind;
		this.ip = ip;
		this.device = device;
		this.userAgent = userAgent;
		this.createdAt = createdAt;
	}

	public Long getId() {
		return id;
	}

	public Long getUserId() {
		return userId;
	}

	public Kind getKind() {
		return kind;
	}

	public String getIp() {
		return ip;
	}

	public String getDevice() {
		return device;
	}

	public String getUserAgent() {
		return userAgent;
	}

	public LocalDateTime getCreatedAt() {
		return createdAt;
	}
}
