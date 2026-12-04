package com.viplikesub.user;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record UserRow(Long id, String username, String email, Role role, Tier tier, boolean locked, BigDecimal balance,
		LocalDateTime createdAt, boolean apiAllowed, String apiKeyHint) {
}
