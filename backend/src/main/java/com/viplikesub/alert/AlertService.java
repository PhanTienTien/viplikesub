package com.viplikesub.alert;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.viplikesub.common.Times;

/**
 * Ghi cảnh báo vào hàng đợi `alerts` (trong transaction của nơi gọi). Không gọi mạng ở đây: CP5 thêm worker gửi
 * Telegram cho các dòng chưa gửi. Người gọi chịu trách nhiệm che key trong message.
 */
@Service
public class AlertService {

	private static final Logger log = LoggerFactory.getLogger(AlertService.class);
	private static final int MAX = 1000;

	private final AlertRepository repo;

	public AlertService(AlertRepository repo) {
		this.repo = repo;
	}

	@Transactional
	public void raise(Alert.Level level, String code, String message) {
		String m = message.length() > MAX ? message.substring(0, MAX - 1) + "…" : message;
		repo.save(new Alert(level, code, m, Times.now()));
		log.warn("[ALERT {}] {}: {}", level, code, m);
	}

	@Transactional(readOnly = true)
	public Page<Alert> list(Pageable pageable) {
		return repo.findAll(pageable);
	}
}
