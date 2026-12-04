package com.viplikesub.reseller;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** API key của một khách. Không bao giờ lưu key gốc. */
@Entity
@Table(name = "api_keys")
public class ApiKey {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Column(name = "key_hash", nullable = false, length = 64)
	private String keyHash;

	/** 4 ký tự cuối, chỉ để nhận biết. */
	@Column(nullable = false, length = 8)
	private String hint;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	protected ApiKey() {
	}

	ApiKey(Long userId) {
		this.userId = userId;
	}

	void replace(String keyHash, String hint, LocalDateTime now) {
		this.keyHash = keyHash;
		this.hint = hint;
		this.createdAt = now;
	}

	public Long getUserId() {
		return userId;
	}

	public String getHint() {
		return hint;
	}

	public LocalDateTime getCreatedAt() {
		return createdAt;
	}
}
