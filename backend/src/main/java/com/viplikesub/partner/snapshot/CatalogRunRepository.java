package com.viplikesub.partner.snapshot;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CatalogRunRepository extends JpaRepository<CatalogRun, Long> {

	Optional<CatalogRun> findTopByOrderByIdDesc();

	Optional<CatalogRun> findTopByOutcomeOrderByIdDesc(CatalogRun.Outcome outcome);
}
