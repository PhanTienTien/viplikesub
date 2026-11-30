package com.viplikesub.order;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SubmissionRepository extends JpaRepository<Submission, Long> {

	Optional<Submission> findByOrderId(Long orderId);

	List<Submission> findByOrderIdIn(Collection<Long> orderIds);

	Optional<Submission> findByPartnerOrderId(String partnerOrderId);

	/** Ứng viên để gửi: QUEUED, hoặc RETRY_WAIT đã tới hạn. Việc nhận thật sự làm bằng {@link #claim}. */
	@Query("""
			select s.id from Submission s
			where s.attempts < s.maxAttempts
			  and (s.state = com.viplikesub.order.SubmissionState.QUEUED
			       or (s.state = com.viplikesub.order.SubmissionState.RETRY_WAIT and s.nextAttemptAt <= :now))
			order by s.id
			""")
	List<Long> candidates(@Param("now") LocalDateTime now, Pageable limit);

	/**
	 * Nhận việc CÓ ĐIỀU KIỆN. Hai worker cùng nhận một dòng: chỉ một UPDATE ảnh hưởng 1 dòng. Trả về số dòng bị ảnh hưởng.
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update Submission s
			set s.state = com.viplikesub.order.SubmissionState.SENDING, s.leaseOwner = :owner, s.leaseUntil = :until,
			    s.attempts = s.attempts + 1, s.updatedAt = :now
			where s.id = :id and s.attempts < s.maxAttempts
			  and (s.state = com.viplikesub.order.SubmissionState.QUEUED
			       or (s.state = com.viplikesub.order.SubmissionState.RETRY_WAIT and s.nextAttemptAt <= :now))
			""")
	int claim(@Param("id") Long id, @Param("owner") String owner, @Param("until") LocalDateTime until,
			@Param("now") LocalDateTime now);

	@Query("""
			select s.id from Submission s
			where s.state = com.viplikesub.order.SubmissionState.SENDING and s.leaseUntil < :now
			""")
	List<Long> expiredLeases(@Param("now") LocalDateTime now);

	/** Đơn đã gửi đang chạy, ưu tiên đơn lâu chưa đồng bộ. */
	@Query("""
			select s from Submission s, Order o
			where o.id = s.orderId and s.state = com.viplikesub.order.SubmissionState.SENT
			  and o.status = com.viplikesub.order.OrderStatus.PROCESSING and s.partnerOrderId is not null
			  and s.id > :afterId
			order by s.id
			""")
	List<Submission> syncBatch(@Param("afterId") Long afterId, Pageable limit);
}
