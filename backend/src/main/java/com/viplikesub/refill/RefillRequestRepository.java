package com.viplikesub.refill;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefillRequestRepository extends JpaRepository<RefillRequest, Long> {

	List<RefillRequest> findByOrderIdOrderByIdDesc(Long orderId);

	Optional<RefillRequest> findTopByOrderIdOrderByIdDesc(Long orderId);

	Optional<RefillRequest> findTopByOrderIdAndStateOrderByIdDesc(Long orderId, RefillRequest.State state);

	long countByOrderId(Long orderId);

	/** Yêu cầu mới nhất của mỗi đơn trong danh sách. */
	@Query("""
			select r from RefillRequest r
			where r.orderId in :ids and r.id = (select max(x.id) from RefillRequest x where x.orderId = r.orderId)
			""")
	List<RefillRequest> latestFor(@Param("ids") Collection<Long> orderIds);

	@Query("""
			select r from RefillRequest r
			where r.state = com.viplikesub.refill.RefillRequest.State.SUBMITTED and r.partnerRefillId is not null
			  and r.id > :afterId
			order by r.id
			""")
	List<RefillRequest> syncBatch(@Param("afterId") Long afterId, Pageable limit);

	@Query("select r from RefillRequest r where (:state is null or r.state = :state)")
	Page<RefillRequest> search(@Param("state") RefillRequest.State state, Pageable pageable);
}
