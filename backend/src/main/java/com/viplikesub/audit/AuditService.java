package com.viplikesub.audit;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.viplikesub.common.Times;

/** Ghi lịch sử thao tác của admin. Luôn chạy trong transaction của thao tác gốc. */
@Service
public class AuditService {

	private final AuditLogRepository repo;

	public AuditService(AuditLogRepository repo) {
		this.repo = repo;
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void record(Long actorId, String action, String targetType, Object targetId, String reason, String payload) {
		repo.save(new AuditLog(actorId, action, targetType, String.valueOf(targetId), reason, payload, Times.now()));
	}
}
