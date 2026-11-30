package com.viplikesub.order;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderRefundRepository extends JpaRepository<OrderRefund, Long> {

	boolean existsByOrderId(Long orderId);

	Optional<OrderRefund> findByOrderId(Long orderId);

	List<OrderRefund> findByOrderIdIn(Collection<Long> orderIds);

	long countByOrderId(Long orderId);
}
