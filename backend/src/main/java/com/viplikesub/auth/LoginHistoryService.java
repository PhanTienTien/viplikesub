package com.viplikesub.auth;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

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
 * Ghi lịch sử đăng nhập / truy cập (chỉ DB, không gọi mạng) và xoá bản ghi cũ hơn {@link #KEEP}. Đăng ký luôn ghi;
 * đăng nhập và mỗi request đã xác thực chỉ ghi thêm 1 dòng khi so với dòng gần nhất của tài khoản: đã qua
 * {@link #REPEAT_AFTER}, hoặc IP khác, hoặc thiết bị (mô tả ngắn từ User-Agent) khác. Dòng gần nhất giữ trong bộ nhớ,
 * chỉ đọc DB khi chưa có, để request thường không tốn thêm truy vấn. IP lấy từ
 * {@code getRemoteAddr()}: ở prod đứng sau Caddy với {@code server.forward-headers-strategy=framework} nên là IP thật
 * của khách; profile khác không tin header X-Forwarded-For do client gửi.
 */
@Service
public class LoginHistoryService {

	private static final Logger log = LoggerFactory.getLogger(LoginHistoryService.class);
	static final Duration KEEP = Duration.ofDays(90);
	static final int CLEANUP_BATCH = 1000;
	static final Duration REPEAT_AFTER = Duration.ofHours(4);

	/** Dòng gần nhất đã ghi của 1 tài khoản. */
	record Seen(String ip, String device, LocalDateTime at) {
	}

	private final ConcurrentHashMap<Long, Seen> last = new ConcurrentHashMap<>();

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

	/** Đăng ký / đăng nhập. Chạy trong transaction của nơi gọi. */
	@Transactional
	public void record(Long userId, LoginHistory.Kind kind, Client client) {
		Entry e = Entry.of(client);
		LocalDateTime now = Times.now();
		if (kind == LoginHistory.Kind.REGISTER) {
			last.put(userId, new Seen(e.ip(), e.device(), now));
		} else if (!claim(userId, e, now)) {
			return;
		}
		save(userId, kind, e, now);
	}

	/**
	 * Gọi từ {@link JwtAuthFilter} cho mỗi request có token hợp lệ. Transaction riêng, không bao giờ ném lỗi ra
	 * request của khách.
	 */
	public void access(Long userId, Client client) {
		try {
			Entry e = Entry.of(client);
			LocalDateTime now = Times.now();
			if (claim(userId, e, now)) {
				tx.executeWithoutResult(s -> save(userId, LoginHistory.Kind.ACCESS, e, now));
			}
		} catch (RuntimeException ex) {
			log.warn("Ghi lịch sử truy cập lỗi (user {}): {}", userId, ex.toString());
		}
	}

	/** Có cần ghi dòng mới so với dòng gần nhất không. */
	static boolean isNew(Seen prev, String ip, String device, LocalDateTime now) {
		return prev == null || !Objects.equals(prev.ip(), ip) || !Objects.equals(prev.device(), device)
				|| !now.isBefore(prev.at().plus(REPEAT_AFTER));
	}

	/** Quyết định và giữ chỗ nguyên tử theo tài khoản: request đồng thời chỉ 1 cái được ghi. */
	private boolean claim(Long userId, Entry e, LocalDateTime now) {
		if (!last.containsKey(userId)) {
			repo.findFirstByUserIdOrderByIdDesc(userId)
					.ifPresent(h -> last.putIfAbsent(userId, new Seen(h.getIp(), h.getDevice(), h.getCreatedAt())));
		}
		boolean[] claimed = { false };
		last.compute(userId, (k, prev) -> {
			if (isNew(prev, e.ip(), e.device(), now)) {
				claimed[0] = true;
				return new Seen(e.ip(), e.device(), now);
			}
			return prev;
		});
		return claimed[0];
	}

	private void save(Long userId, LoginHistory.Kind kind, Entry e, LocalDateTime now) {
		try {
			repo.save(new LoginHistory(userId, kind, e.ip(), e.device(), e.userAgent(), now));
		} catch (RuntimeException ex) {
			last.remove(userId);
			throw ex;
		}
	}

	/** Bỏ dòng nhớ đã quá {@link #REPEAT_AFTER}: lần sau đằng nào cũng ghi, đọc lại DB cho kết quả như nhau. */
	@Scheduled(fixedDelay = 1, timeUnit = java.util.concurrent.TimeUnit.HOURS)
	void evictStale() {
		LocalDateTime cutoff = Times.now().minus(REPEAT_AFTER);
		last.values().removeIf(v -> v.at().isBefore(cutoff));
	}

	/** Chỉ cho test: quên dòng nhớ để đọc lại từ DB. */
	void forgetAll() {
		last.clear();
	}

	void remember(Long userId, Seen seen) {
		last.put(userId, seen);
	}

	int remembered() {
		return last.size();
	}

	private record Entry(String ip, String device, String userAgent) {

		static Entry of(Client client) {
			String ip = cut(client == null ? null : client.ip(), LoginHistory.IP_MAX);
			String ua = client == null ? null : client.userAgent();
			return new Entry(ip, UserAgents.describe(ua), cut(ua, LoginHistory.UA_MAX));
		}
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
