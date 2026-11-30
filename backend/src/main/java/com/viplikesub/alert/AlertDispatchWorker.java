package com.viplikesub.alert;

import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.viplikesub.common.Times;
import com.viplikesub.settings.SettingsService;

/**
 * Gửi cảnh báo WARN / CRITICAL chưa gửi sang Telegram, NGOÀI transaction. INFO chỉ xem trong trang Cảnh báo. Lỗi → thử lại
 * ở vòng sau, quá {@value #MAX_ATTEMPTS} lần thì bỏ qua. Chưa cấu hình Telegram → không làm gì (cảnh báo vẫn chờ).
 */
@Service
public class AlertDispatchWorker {

	private static final Logger log = LoggerFactory.getLogger(AlertDispatchWorker.class);
	static final int BATCH = 20;
	static final int MAX_ATTEMPTS = 10;
	static final java.time.ZoneId VN = java.time.ZoneId.of("Asia/Ho_Chi_Minh");
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");

	private final AlertRepository alerts;
	private final TelegramSender telegram;
	private final SettingsService settings;
	private final TransactionTemplate tx;

	public AlertDispatchWorker(AlertRepository alerts, TelegramSender telegram, SettingsService settings,
			TransactionTemplate tx) {
		this.alerts = alerts;
		this.telegram = telegram;
		this.settings = settings;
		this.tx = tx;
	}

	@Scheduled(fixedDelayString = "${alert.dispatch-interval}", initialDelayString = "${alert.dispatch-interval}")
	void scheduled() {
		try {
			runOnce();
		} catch (RuntimeException e) {
			log.error("Gửi cảnh báo lỗi", e);
		}
	}

	/** Trả số cảnh báo đã gửi thành công. */
	public int runOnce() {
		if (!telegram.configured()) {
			return 0;
		}
		List<Alert> batch = alerts.pending(PageRequest.of(0, BATCH));
		String site = settings.get("site.name");
		int sent = 0;
		for (Alert a : batch) {
			if (a.getLevel() == Alert.Level.INFO) {
				tx.executeWithoutResult(s -> alerts.findById(a.getId()).ifPresent(Alert::markSkipped));
				continue;
			}
			TelegramSender.Result r = telegram.send(format(site, a)); // NGOÀI transaction
			tx.executeWithoutResult(s -> alerts.findById(a.getId()).ifPresent(x -> {
				if (r.ok()) {
					x.markSent(Times.now());
				} else if (x.markFailed(r.error()) >= MAX_ATTEMPTS) {
					x.markSkipped();
				}
			}));
			if (r.ok()) {
				sent++;
			} else {
				log.warn("Gửi Telegram thất bại cho cảnh báo #{}: {}", a.getId(), r.error());
			}
		}
		return sent;
	}

	static String format(String site, Alert a) {
		String level = switch (a.getLevel()) {
			case CRITICAL -> "NGHIÊM TRỌNG";
			case WARN -> "Cảnh báo";
			case INFO -> "Thông tin";
		};
		String when = a.getCreatedAt().atOffset(ZoneOffset.UTC).atZoneSameInstant(VN).format(TIME);
		return "[" + (site == null || site.isBlank() ? "viplikesub" : site) + "] " + level + " · " + when + "\n"
				+ a.getMessage();
	}
}
