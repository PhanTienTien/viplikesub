package com.viplikesub.wallet;

import java.time.LocalDateTime;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TopupRequestRepository extends JpaRepository<TopupRequest, Long> {

	boolean existsByCode(String code);

	long countByStatus(TopupStatus status);

	@Query("""
			select t from TopupRequest t
			where t.userId = :userId and (:from is null or t.createdAt >= :from) and (:to is null or t.createdAt < :to)
			""")
	Page<TopupRequest> findMine(@Param("userId") Long userId, @Param("from") LocalDateTime from,
			@Param("to") LocalDateTime to, Pageable pageable);

	@Query("""
			select sum(t.amount) from TopupRequest t
			where t.userId = :userId and t.status = com.viplikesub.wallet.TopupStatus.APPROVED
			  and (:from is null or t.createdAt >= :from) and (:to is null or t.createdAt < :to)
			""")
	java.math.BigDecimal sumApproved(@Param("userId") Long userId, @Param("from") LocalDateTime from,
			@Param("to") LocalDateTime to);

	/**
	 * Chuyển trạng thái CÓ ĐIỀU KIỆN: chỉ khi đang PENDING. Trả về số dòng bị ảnh hưởng (0 = đã có người xử lý trước).
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update TopupRequest t
			set t.status = :to, t.reviewedBy = :by, t.reviewedAt = :at, t.note = :note
			where t.id = :id and t.status = com.viplikesub.wallet.TopupStatus.PENDING
			""")
	int review(@Param("id") Long id, @Param("to") TopupStatus to, @Param("by") Long by, @Param("at") LocalDateTime at,
			@Param("note") String note);

	@Query(value = """
			select new com.viplikesub.wallet.TopupRow(t.id, t.code, t.amount, t.status, t.note, t.createdAt, t.reviewedAt,
			       u.id, u.username, t.senderName, t.senderBank)
			from TopupRequest t join com.viplikesub.user.User u on u.id = t.userId
			where (:status is null or t.status = :status)
			  and (:q is null or lower(t.code) like :q or u.username like :q or lower(t.senderName) like :q)
			""", countQuery = """
			select count(t) from TopupRequest t join com.viplikesub.user.User u on u.id = t.userId
			where (:status is null or t.status = :status)
			  and (:q is null or lower(t.code) like :q or u.username like :q or lower(t.senderName) like :q)
			""")
	Page<TopupRow> search(@Param("status") TopupStatus status, @Param("q") String q, Pageable pageable);
}
