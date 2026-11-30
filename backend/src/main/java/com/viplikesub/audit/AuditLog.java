package com.viplikesub.audit;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "audit_log")
public class AuditLog {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "actor_id")
	private Long actorId;

	@Column(nullable = false, length = 50)
	private String action;

	@Column(name = "target_type", nullable = false, length = 50)
	private String targetType;

	@Column(name = "target_id", nullable = false, length = 64)
	private String targetId;

	@Column(length = 500)
	private String reason;

	@Column(columnDefinition = "TEXT")
	private String payload;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	protected AuditLog() {
	}

	public AuditLog(Long actorId, String action, String targetType, String targetId, String reason, String payload,
			LocalDateTime createdAt) {
		this.actorId = actorId;
		this.action = action;
		this.targetType = targetType;
		this.targetId = targetId;
		this.reason = reason;
		this.payload = payload;
		this.createdAt = createdAt;
	}

	public Long getId() {
		return id;
	}

	public Long getActorId() {
		return actorId;
	}

	public String getAction() {
		return action;
	}

	public String getTargetType() {
		return targetType;
	}

	public String getTargetId() {
		return targetId;
	}

	public String getReason() {
		return reason;
	}

	public String getPayload() {
		return payload;
	}
}
