package com.viplikesub.wallet;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "wallets")
public class Wallet {

	@Id
	@Column(name = "user_id")
	private Long userId;

	@Column(nullable = false, precision = 18, scale = 2)
	private BigDecimal balance;

	@Column(name = "updated_at", nullable = false)
	private LocalDateTime updatedAt;

	protected Wallet() {
	}

	Wallet(Long userId, BigDecimal balance, LocalDateTime updatedAt) {
		this.userId = userId;
		this.balance = balance;
		this.updatedAt = updatedAt;
	}

	public Long getUserId() {
		return userId;
	}

	public BigDecimal getBalance() {
		return balance;
	}

	void setBalance(BigDecimal balance, LocalDateTime at) {
		this.balance = balance;
		this.updatedAt = at;
	}
}
