package com.viplikesub.refill;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.viplikesub.alert.Alert;
import com.viplikesub.alert.AlertService;
import com.viplikesub.common.Times;
import com.viplikesub.partner.PartnerException;
import com.viplikesub.partner.Smm17Client;

/** Đồng bộ trạng thái bảo hành theo lô (`refills=`), NGOÀI transaction. Chỉ lưu trạng thái, không đụng ví. */
@Service
public class RefillSyncWorker {

	private static final Logger log = LoggerFactory.getLogger(RefillSyncWorker.class);
	static final int MAX_BATCHES = 50;

	private final RefillRequestRepository refills;
	private final Smm17Client client;
	private final AlertService alerts;
	private final TransactionTemplate tx;

	public RefillSyncWorker(RefillRequestRepository refills, Smm17Client client, AlertService alerts,
			TransactionTemplate tx) {
		this.refills = refills;
		this.client = client;
		this.alerts = alerts;
		this.tx = tx;
	}

	@Scheduled(fixedDelayString = "${refills.sync-interval}", initialDelayString = "${refills.sync-interval}")
	void scheduled() {
		try {
			runOnce();
		} catch (RuntimeException e) {
			log.error("Đồng bộ bảo hành lỗi", e);
		}
	}

	public int runOnce() {
		long afterId = 0;
		int handled = 0;
		for (int b = 0; b < MAX_BATCHES; b++) {
			List<RefillRequest> batch = refills.syncBatch(afterId, PageRequest.of(0, Smm17Client.MAX_STATUS_BATCH));
			if (batch.isEmpty()) {
				break;
			}
			afterId = batch.getLast().getId();
			Map<String, Long> byPartnerId = new LinkedHashMap<>();
			batch.forEach(r -> byPartnerId.put(r.getPartnerRefillId(), r.getId()));
			Map<String, String> statuses;
			try {
				statuses = client.refillStatus(List.copyOf(byPartnerId.keySet()));
			} catch (PartnerException e) {
				tx.executeWithoutResult(s -> alerts.raise(Alert.Level.WARN, "refill_sync_failed",
						"Không lấy được trạng thái bảo hành từ đối tác: " + e.getMessage()));
				break;
			}
			for (Map.Entry<String, String> e : statuses.entrySet()) {
				Long id = byPartnerId.get(e.getKey());
				tx.executeWithoutResult(s -> refills.findById(id).ifPresent(r -> r.synced(e.getValue(), Times.now())));
				handled++;
			}
		}
		return handled;
	}
}
