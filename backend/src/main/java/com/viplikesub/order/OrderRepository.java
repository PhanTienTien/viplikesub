package com.viplikesub.order;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

public interface OrderRepository extends JpaRepository<Order, Long> {

	/** Khoá dòng đơn: mọi chuyển trạng thái + hoàn tiền đi qua khoá này để tuần tự hoá. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select o from Order o where o.id = :id")
	Optional<Order> lockById(@Param("id") Long id);

	Page<Order> findByUserId(Long userId, Pageable pageable);

	Page<Order> findByUserIdAndStatusNot(Long userId, OrderStatus status, Pageable pageable);

	Optional<Order> findByUserIdAndApiRequestHash(Long userId, String apiRequestHash);

	Optional<Order> findByIdAndUserId(Long id, Long userId);

	long countByStatus(OrderStatus status);

	/** [createdAt, partnerCharge] của đơn tạo từ mốc UTC {@code from} (cho Tổng quan). */
	@Query("select o.createdAt, o.partnerCharge from Order o where o.createdAt >= :from")
	java.util.List<Object[]> createdSince(@Param("from") java.time.LocalDateTime from);

	@Query(value = """
			select o from Order o, com.viplikesub.user.User u
			where u.id = o.userId
			  and (:status is null or o.status = :status)
			  and (:userId is null or o.userId = :userId)
			  and (:q is null or lower(o.link) like :q or u.username like :q or str(o.id) = :exact)
			""", countQuery = """
			select count(o) from Order o, com.viplikesub.user.User u
			where u.id = o.userId
			  and (:status is null or o.status = :status)
			  and (:userId is null or o.userId = :userId)
			  and (:q is null or lower(o.link) like :q or u.username like :q or str(o.id) = :exact)
			""")
	Page<Order> search(@Param("status") OrderStatus status, @Param("userId") Long userId, @Param("q") String q,
			@Param("exact") String exact, Pageable pageable);
}
