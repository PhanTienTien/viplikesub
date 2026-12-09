package com.viplikesub.user;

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
@Table(name = "users")
public class User {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 30)
	private String username;

	@Column(nullable = false, length = 190)
	private String email;

	@Column(name = "password_hash", nullable = false, length = 100)
	private String passwordHash;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private Role role;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private Tier tier;

	@Column(nullable = false)
	private boolean locked;

	/** Admin cấp quyền dùng API bán lại. */
	@Column(name = "api_allowed", nullable = false)
	private boolean apiAllowed;

	/** Tăng mỗi khi đổi mật khẩu hoặc bị khoá: mọi token cũ mất hiệu lực. */
	@Column(name = "token_version", nullable = false)
	private int tokenVersion;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	/** Tên tài khoản chuyển tiền khách lưu cho lần nạp sau. */
	@Column(name = "topup_sender_name", length = 100)
	private String topupSenderName;

	@Column(name = "topup_sender_bank", length = 100)
	private String topupSenderBank;

	protected User() {
	}

	public User(String username, String email, String passwordHash, Role role, LocalDateTime createdAt) {
		this.username = username;
		this.email = email;
		this.passwordHash = passwordHash;
		this.role = role;
		this.tier = Tier.REGULAR;
		this.createdAt = createdAt;
	}

	public void bumpTokenVersion() {
		this.tokenVersion++;
	}

	public Long getId() {
		return id;
	}

	public String getUsername() {
		return username;
	}

	public String getEmail() {
		return email;
	}

	public void setEmail(String email) {
		this.email = email;
	}

	public String getPasswordHash() {
		return passwordHash;
	}

	public void setPasswordHash(String passwordHash) {
		this.passwordHash = passwordHash;
	}

	public Role getRole() {
		return role;
	}

	public Tier getTier() {
		return tier;
	}

	public void setTier(Tier tier) {
		this.tier = tier;
	}

	public boolean isLocked() {
		return locked;
	}

	public void setLocked(boolean locked) {
		this.locked = locked;
	}

	public boolean isApiAllowed() {
		return apiAllowed;
	}

	public void setApiAllowed(boolean apiAllowed) {
		this.apiAllowed = apiAllowed;
	}

	public int getTokenVersion() {
		return tokenVersion;
	}

	public LocalDateTime getCreatedAt() {
		return createdAt;
	}

	public String getTopupSenderName() {
		return topupSenderName;
	}

	public String getTopupSenderBank() {
		return topupSenderBank;
	}

	public void rememberTopupSender(String name, String bank) {
		this.topupSenderName = name;
		this.topupSenderBank = bank;
	}
}
