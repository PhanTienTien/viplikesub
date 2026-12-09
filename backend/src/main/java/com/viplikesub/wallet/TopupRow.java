package com.viplikesub.wallet;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record TopupRow(Long id, String code, BigDecimal amount, TopupStatus status, String note,
		LocalDateTime createdAt, LocalDateTime reviewedAt, Long userId, String username, String senderName,
		String senderBank) {
}
