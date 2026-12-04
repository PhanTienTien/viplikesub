package com.viplikesub.alert;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface AlertRepository extends JpaRepository<Alert, Long> {

	List<Alert> findByCodeOrderByIdAsc(String code);

	/** Đúng thứ tự phát sinh (admin đọc tin Telegram từ trên xuống), không xếp theo mức. */
	@Query("select a from Alert a where a.sentAt is null and a.skipped = false order by a.id")
	List<Alert> pending(Pageable limit);

	Page<Alert> findByCode(String code, Pageable pageable);

	Page<Alert> findByCodeNot(String code, Pageable pageable);

	@Query("select count(a) from Alert a where a.sentAt is null and a.skipped = false")
	long countPending();
}
