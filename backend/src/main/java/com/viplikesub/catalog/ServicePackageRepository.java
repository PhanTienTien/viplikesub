package com.viplikesub.catalog;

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

public interface ServicePackageRepository extends JpaRepository<ServicePackage, Long> {

	List<ServicePackage> findByStatusNot(PackageStatus status);

	List<ServicePackage> findByStatus(PackageStatus status);

	long countByStatus(PackageStatus status);

	List<ServicePackage> findByProductId(Long productId);

	boolean existsByPartnerServiceId(String partnerServiceId);

	@Query("select p.partnerServiceId, count(p) from ServicePackage p where p.partnerServiceId in :ids group by p.partnerServiceId")
	List<Object[]> countByPartnerServiceIds(@Param("ids") Collection<String> ids);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select p from ServicePackage p where p.id = :id")
	Optional<ServicePackage> lockById(@Param("id") Long id);

	@Query(value = """
			select p from ServicePackage p, Product pr
			where pr.id = p.productId
			  and (:status is null or p.status = :status)
			  and (:categoryId is null or pr.categoryId = :categoryId)
			  and (:q is null or lower(p.name) like :q or lower(pr.name) like :q or p.partnerServiceId like :q)
			""", countQuery = """
			select count(p) from ServicePackage p, Product pr
			where pr.id = p.productId
			  and (:status is null or p.status = :status)
			  and (:categoryId is null or pr.categoryId = :categoryId)
			  and (:q is null or lower(p.name) like :q or lower(pr.name) like :q or p.partnerServiceId like :q)
			""")
	Page<ServicePackage> search(@Param("status") PackageStatus status, @Param("categoryId") Long categoryId,
			@Param("q") String q, Pageable pageable);
}
