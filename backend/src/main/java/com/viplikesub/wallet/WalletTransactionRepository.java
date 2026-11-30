package com.viplikesub.wallet;

import java.math.BigDecimal;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WalletTransactionRepository extends JpaRepository<WalletTransaction, Long> {

	Page<WalletTransaction> findByUserId(Long userId, Pageable pageable);

	long countByUserId(Long userId);

	long countByTopupId(Long topupId);

	@Query("select coalesce(sum(t.amount), 0) from WalletTransaction t where t.userId = :userId")
	BigDecimal sumByUserId(@Param("userId") Long userId);

	/** [type, amount, createdAt] của các dòng trừ đơn / hoàn tiền / nạp từ mốc UTC {@code from} (cho Tổng quan). */
	@Query("""
			select t.type, t.amount, t.createdAt from WalletTransaction t
			where t.createdAt >= :from and t.type in (com.viplikesub.wallet.TxType.ORDER_DEBIT,
			      com.viplikesub.wallet.TxType.REFUND, com.viplikesub.wallet.TxType.TOPUP)
			""")
	java.util.List<Object[]> movementsSince(@Param("from") java.time.LocalDateTime from);
}
