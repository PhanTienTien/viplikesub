package com.viplikesub.alert;

import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface AlertRepository extends JpaRepository<Alert, Long> {

	List<Alert> findByCodeOrderByIdAsc(String code);

	@Query("select a from Alert a where a.sentAt is null and a.skipped = false order by a.id")
	List<Alert> pending(Pageable limit);

	@Query("select count(a) from Alert a where a.sentAt is null and a.skipped = false")
	long countPending();
}
