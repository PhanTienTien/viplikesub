package com.viplikesub.support;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

public interface SupportRequestRepository extends JpaRepository<SupportRequest, Long> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select r from SupportRequest r where r.id = :id")
	Optional<SupportRequest> lockById(@Param("id") Long id);

	long countByOrderId(Long orderId);

	/** Yêu cầu mới nhất của mỗi đơn trong danh sách. */
	@Query("""
			select r from SupportRequest r
			where r.orderId in :ids and r.id = (select max(x.id) from SupportRequest x where x.orderId = r.orderId)
			""")
	List<SupportRequest> latestFor(@Param("ids") Collection<Long> orderIds);

	@Query("select r from SupportRequest r where (:state is null or r.state = :state)")
	Page<SupportRequest> search(@Param("state") SupportRequest.State state, Pageable pageable);
}
