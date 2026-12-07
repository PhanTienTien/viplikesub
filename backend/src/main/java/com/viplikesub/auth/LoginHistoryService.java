package com.viplikesub.auth;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.viplikesub.common.Times;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Ghi lịch sử đăng nhập thành công (chỉ DB, không gọi mạng) và xoá bản ghi cũ hơn {@link #KEEP}. IP lấy từ
 * {@code getRemoteAddr()}: ở prod đứng sau Caddy với {@code server.forward-headers-strategy=framework} nên là IP thật
 * của khách; profile khác không tin header X-Forwarded-For do client gửi.
 */
@Service
public class LoginHistoryService {

	private static final Logger log = LoggerFactory.getLogger(LoginHistoryService.class);
	static final Duration KEEP = Duration.ofDays(90);
	static final int CLEANUP_BATCH = 1000;

	/** Thông tin lấy từ request, tách khỏi servlet để AuthService dễ test. */
	public record Client(String ip, String userAgent) {

		public static Client of(HttpServletRequest req) {
			return new Client(req.getRemoteAddr(), req.getHeader("User-Agent"));
		}
	}

	private final LoginHistoryRepository repo;
	private final TransactionTemplate tx;

	public LoginHistoryService(LoginHistoryRepository repo, TransactionTemplate tx) {
		this.repo = repo;
		this.tx = tx;
	}

	/** Chạy trong transaction của nơi gọi (đăng nhập / đăng ký). */
	@Transactional
	public void record(Long userId, LoginHistory.Kind kind, Client client) {
		String ip = cut(client == null ? null : client.ip(), LoginHistory.IP_MAX);
		String ua = client == null ? null : client.userAgent();
		repo.save(new LoginHistory(userId, kind, ip, UserAgents.describe(ua), cut(ua, LoginHistory.UA_MAX), Times.now()));
	}

	@Scheduled(cron = "0 30 3 * * *", zone = "Asia/Ho_Chi_Minh")
	void scheduledCleanup() {
		try {
			int n = cleanup();
			if (n > 0) {
				log.info("Đã xoá {} bản ghi lịch sử đăng nhập cũ hơn {} ngày", n, KEEP.toDays());
			}
		} catch (RuntimeException e) {
			log.error("Xoá lịch sử đăng nhập cũ lỗi", e);
		}
	}

	/** Xoá theo lô để không khoá bảng lâu. Trả số bản ghi đã xoá. */
	public int cleanup() {
		LocalDateTime before = Times.now().minus(KEEP);
		int total = 0;
		while (true) {
			List<Long> ids = repo.idsOlderThan(before, PageRequest.of(0, CLEANUP_BATCH));
			if (ids.isEmpty()) {
				return total;
			}
			Integer n = tx.execute(s -> repo.deleteByIds(ids));
			total += n == null ? 0 : n;
			if (ids.size() < CLEANUP_BATCH) {
				return total;
			}
		}
	}

	private static String cut(String s, int max) {
		if (s == null || s.isBlank()) {
			return null;
		}
		String t = s.strip();
		return t.length() > max ? t.substring(0, max) : t;
	}
}
