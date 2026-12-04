package com.viplikesub.order;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.viplikesub.alert.Alert;
import com.viplikesub.alert.AlertService;
import com.viplikesub.catalog.ServicePackageRepository;
import com.viplikesub.common.Times;
import com.viplikesub.partner.Smm17Client;
import com.viplikesub.partner.Smm17Client.Rejected;
import com.viplikesub.partner.Smm17Client.Retryable;
import com.viplikesub.partner.Smm17Client.Sent;
import com.viplikesub.partner.Smm17Client.SubmitResult;
import com.viplikesub.partner.Smm17Client.Unknown;
import com.viplikesub.user.UserRepository;

import jakarta.persistence.EntityManager;

/**
 * Gửi đơn sang đối tác SAU khi đơn đã commit. Mỗi dòng được nhận bằng UPDATE có điều kiện + lease nên hai worker không
 * bao giờ gửi trùng. Lời gọi `add` chạy NGOÀI transaction. Kết quả KHÔNG RÕ → cần kiểm tra, không bao giờ tự gửi lại.
 */
@Service
public class SubmitWorker {

	private static final Logger log = LoggerFactory.getLogger(SubmitWorker.class);

	/** Giãn cách gửi lại sau lần thử thứ 1, 2, 3, 4, 5. */
	static final Duration[] BACKOFF = { Duration.ofSeconds(30), Duration.ofMinutes(1), Duration.ofMinutes(2),
			Duration.ofMinutes(5), Duration.ofMinutes(10) };
	/** Lớn hơn connect-timeout + read-timeout để worker đang sống không bị coi là chết. */
	static final Duration LEASE = Duration.ofSeconds(90);
	static final int BATCH = 20;

	private final String owner = "w-" + UUID.randomUUID();
	private final SubmissionRepository submissions;
	private final OrderRepository orders;
	private final ServicePackageRepository packages;
	private final Smm17Client client;
	private final RefundService refunds;
	private final AlertService alerts;
	private final UserRepository users;
	private final TransactionTemplate tx;
	private final EntityManager em;

	public SubmitWorker(SubmissionRepository submissions, OrderRepository orders, ServicePackageRepository packages,
			Smm17Client client, RefundService refunds, AlertService alerts, UserRepository users, TransactionTemplate tx,
			EntityManager em) {
		this.submissions = submissions;
		this.orders = orders;
		this.packages = packages;
		this.client = client;
		this.refunds = refunds;
		this.alerts = alerts;
		this.users = users;
		this.tx = tx;
		this.em = em;
	}

	/** comments = null với đơn Default. */
	record Job(Long submissionId, Long orderId, String serviceId, String link, long quantity, List<String> comments) {
	}

	@Scheduled(fixedDelayString = "${orders.submit-interval}", initialDelayString = "${orders.submit-interval}")
	void scheduled() {
		try {
			runOnce();
		} catch (RuntimeException e) {
			log.error("Worker gửi đơn lỗi", e);
		}
	}

	/** Một vòng: quét lease hết hạn rồi gửi tối đa {@value #BATCH} đơn. Trả số đơn đã gửi đi. */
	public int runOnce() {
		sweepExpiredLeases();
		List<Long> ids = submissions.candidates(Times.now(), PageRequest.of(0, BATCH));
		int sent = 0;
		for (Long id : ids) {
			Job job = tx.execute(s -> claim(id));
			if (job == null) {
				continue; // worker khác đã nhận
			}
			SubmitResult result = send(job); // NGOÀI transaction
			tx.executeWithoutResult(s -> record(job, result));
			sent++;
		}
		return sent;
	}

	private Job claim(Long submissionId) {
		LocalDateTime now = Times.now();
		if (submissions.claim(submissionId, owner, now.plus(LEASE), now) != 1) {
			return null;
		}
		Submission s = submissions.findById(submissionId).orElseThrow();
		Order o = orders.findById(s.getOrderId()).orElseThrow();
		String serviceId = packages.findById(o.getPackageId()).orElseThrow().getPartnerServiceId();
		List<String> comments = o.getComments() == null ? null : CommentList.parse(o.getComments());
		return new Job(s.getId(), o.getId(), serviceId, o.getLink(), o.getQuantity(), comments);
	}

	private SubmitResult send(Job job) {
		try {
			// Chỉ service, link, quantity (+ comments cho Custom Comments). Ghi chú của khách KHÔNG BAO GIỜ được gửi.
			return client.add(job.serviceId(), job.link(), job.quantity(), job.comments());
		} catch (RuntimeException e) {
			// Lỗi ngoài dự kiến: không biết request đã đi hay chưa → coi như KHÔNG RÕ.
			return new Unknown("Lỗi không mong đợi khi gửi: " + e.getClass().getSimpleName());
		}
	}

	private void record(Job job, SubmitResult r) {
		LocalDateTime now = Times.now();
		Order o = orders.lockById(job.orderId()).orElseThrow();
		Submission s = submissions.findById(job.submissionId()).orElseThrow();
		em.refresh(s);
		if (s.getState() != SubmissionState.SENDING || !owner.equals(s.getLeaseOwner())) {
			String extra = r instanceof Sent sent ? " — mã đối tác " + sent.partnerOrderId() : "";
			s.note("Kết quả gửi đến sau khi lease đã hết: " + r.message() + extra, now);
			alerts.raise(Alert.Level.CRITICAL, "order_late_result",
					"Đơn #" + o.getId() + ": kết quả gửi đến muộn, cần kiểm tra trên đối tác. " + r.message() + extra);
			return;
		}
		switch (r) {
			case Sent sent -> {
				s.sent(sent.partnerOrderId(), now);
				o.setStatus(OrderStatus.PROCESSING, now);
				notifyNewOrder(o, "Đã gửi, mã smm17 " + sent.partnerOrderId());
			}
			case Rejected rej -> reject(o, s, "Đối tác từ chối: " + rej.message(), now);
			case Retryable retry -> {
				if (s.getAttempts() >= s.getMaxAttempts()) {
					reject(o, s, "Không gửi được sau " + s.getAttempts() + " lần: " + retry.message(), now);
				} else {
					s.retryAt(now.plus(backoff(s.getAttempts())), retry.message(), now);
				}
			}
			case Unknown unk -> {
				s.unknown(unk.message(), now);
				o.setStatus(OrderStatus.NEEDS_REVIEW, now);
				alerts.raise(Alert.Level.CRITICAL, "order_needs_review", "Đơn #" + o.getId()
						+ " không rõ đối tác đã nhận hay chưa, KHÔNG tự gửi lại. Kiểm tra trên đối tác: " + unk.message());
				notifyNewOrder(o, "KHÔNG RÕ kết quả gửi, cần kiểm tra");
			}
		}
	}

	private void reject(Order o, Submission s, String reason, LocalDateTime now) {
		s.rejected(reason, now);
		o.setStatus(OrderStatus.REJECTED, now);
		refunds.refund(o, OrderRefund.Kind.FULL, o.getTotal(), trim(reason), null);
		notifyNewOrder(o, "Bị từ chối, đã hoàn tiền. " + trim(reason));
	}

	/**
	 * Tin Telegram "đơn mới" khi đơn có kết quả gửi cuối cùng (đã gửi / từ chối / không rõ). Chỉ ghi vào hàng đợi
	 * `alerts` trong transaction hiện tại, không gọi mạng; {@code AlertDispatchWorker} gửi sau.
	 */
	private void notifyNewOrder(Order o, String outcome) {
		String username = users.findById(o.getUserId()).map(u -> u.getUsername()).orElse(null);
		String serviceId = packages.findById(o.getPackageId()).map(p -> p.getPartnerServiceId()).orElse(null);
		alerts.raise(Alert.Level.INFO, OrderNotice.CODE, OrderNotice.text(o, username, serviceId, outcome));
	}

	static Duration backoff(int attemptsDone) {
		int i = Math.clamp(attemptsDone - 1, 0, BACKOFF.length - 1);
		return BACKOFF[i];
	}

	/** Lease hết hạn: worker có thể đã chết SAU khi request tới đối tác → KHÔNG RÕ. */
	void sweepExpiredLeases() {
		for (Long id : submissions.expiredLeases(Times.now())) {
			tx.executeWithoutResult(st -> {
				LocalDateTime now = Times.now();
				Long orderId = submissions.findById(id).orElseThrow().getOrderId();
				Order o = orders.lockById(orderId).orElseThrow();
				Submission s = submissions.findById(id).orElseThrow();
				em.refresh(s);
				if (s.getState() != SubmissionState.SENDING || s.getLeaseUntil() == null
						|| !s.getLeaseUntil().isBefore(now)) {
					return;
				}
				s.unknown("Không ghi được kết quả gửi trước khi hết lease", now);
				o.setStatus(OrderStatus.NEEDS_REVIEW, now);
				alerts.raise(Alert.Level.CRITICAL, "order_needs_review",
						"Đơn #" + o.getId() + ": gửi bị gián đoạn, không rõ đối tác đã nhận chưa. Kiểm tra trên đối tác.");
				notifyNewOrder(o, "KHÔNG RÕ kết quả gửi (bị gián đoạn), cần kiểm tra");
			});
		}
	}

	String owner() {
		return owner;
	}

	private static String trim(String s) {
		return s.length() > 500 ? s.substring(0, 499) + "…" : s;
	}
}
