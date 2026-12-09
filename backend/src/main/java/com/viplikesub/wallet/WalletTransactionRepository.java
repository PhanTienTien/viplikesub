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

	/** Dòng tiền của 1 khách: dòng sổ cái + thông tin đơn (nếu có). */
	record CashflowRow(WalletTransaction tx, String productName, String packageName, Long quantity) {
	}

	record CashflowTotals(BigDecimal credit, BigDecimal debit) {
	}

	/** from / to: mốc UTC [from, to); null = không giới hạn. type null = mọi loại. */
	@Query(value = """
			select new com.viplikesub.wallet.WalletTransactionRepository$CashflowRow(t, o.productName, o.packageName, o.quantity)
			from WalletTransaction t left join com.viplikesub.order.Order o on o.id = t.orderId
			where t.userId = :userId
			  and (:type is null or t.type = :type)
			  and (:from is null or t.createdAt >= :from)
			  and (:to is null or t.createdAt < :to)
			order by t.id desc
			""", countQuery = """
			select count(t) from WalletTransaction t
			where t.userId = :userId
			  and (:type is null or t.type = :type)
			  and (:from is null or t.createdAt >= :from)
			  and (:to is null or t.createdAt < :to)
			""")
	Page<CashflowRow> cashflow(@Param("userId") Long userId, @Param("type") TxType type,
			@Param("from") java.time.LocalDateTime from, @Param("to") java.time.LocalDateTime to, Pageable pageable);

	@Query("""
			select new com.viplikesub.wallet.WalletTransactionRepository$CashflowTotals(
			  coalesce(sum(case when t.amount > 0 then t.amount else 0 end), 0),
			  coalesce(sum(case when t.amount < 0 then t.amount else 0 end), 0))
			from WalletTransaction t
			where t.userId = :userId
			  and (:type is null or t.type = :type)
			  and (:from is null or t.createdAt >= :from)
			  and (:to is null or t.createdAt < :to)
			""")
	CashflowTotals cashflowTotals(@Param("userId") Long userId, @Param("type") TxType type,
			@Param("from") java.time.LocalDateTime from, @Param("to") java.time.LocalDateTime to);
}
