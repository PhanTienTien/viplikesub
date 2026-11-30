package com.viplikesub.partner.snapshot;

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
@Table(name = "partner_catalog_runs")
public class CatalogRun {

	public enum Outcome {
		OK, FAILED, EMPTY
	}

	public enum Trigger {
		SCHEDULED, MANUAL
	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Enumerated(EnumType.STRING)
	@Column(name = "trigger_type", nullable = false, length = 20)
	private Trigger trigger;

	@Column(name = "started_at", nullable = false)
	private LocalDateTime startedAt;

	@Column(name = "finished_at")
	private LocalDateTime finishedAt;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private Outcome outcome;

	@Column(name = "service_count", nullable = false)
	private int serviceCount;

	@Column(name = "removed_count", nullable = false)
	private int removedCount;

	@Column(name = "stopped_count", nullable = false)
	private int stoppedCount;

	@Column(length = 1000)
	private String error;

	protected CatalogRun() {
	}

	CatalogRun(Trigger trigger, LocalDateTime startedAt, LocalDateTime finishedAt, Outcome outcome, int serviceCount,
			int removedCount, int stoppedCount, String error) {
		this.trigger = trigger;
		this.startedAt = startedAt;
		this.finishedAt = finishedAt;
		this.outcome = outcome;
		this.serviceCount = serviceCount;
		this.removedCount = removedCount;
		this.stoppedCount = stoppedCount;
		this.error = error;
	}

	public Long getId() {
		return id;
	}

	public Trigger getTrigger() {
		return trigger;
	}

	public LocalDateTime getStartedAt() {
		return startedAt;
	}

	public LocalDateTime getFinishedAt() {
		return finishedAt;
	}

	public Outcome getOutcome() {
		return outcome;
	}

	public int getServiceCount() {
		return serviceCount;
	}

	public int getRemovedCount() {
		return removedCount;
	}

	public int getStoppedCount() {
		return stoppedCount;
	}

	public String getError() {
		return error;
	}
}
