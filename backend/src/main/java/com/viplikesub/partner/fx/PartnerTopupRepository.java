package com.viplikesub.partner.fx;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PartnerTopupRepository extends JpaRepository<PartnerTopup, Long> {

	/** Lần nạp gần nhất (id lớn nhất). */
	Optional<PartnerTopup> findTopByOrderByIdDesc();
}
