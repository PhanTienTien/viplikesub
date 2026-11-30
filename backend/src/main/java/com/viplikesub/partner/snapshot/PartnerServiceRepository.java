package com.viplikesub.partner.snapshot;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PartnerServiceRepository extends JpaRepository<PartnerService, String> {

	long countByPresentTrue();

	@Query("select distinct s.category from PartnerService s where s.present = true order by s.category")
	List<String> presentCategories();

	@Query(value = """
			select s from PartnerService s
			where (:q is null or lower(s.name) like :q or s.serviceId = :exact)
			  and (:category is null or s.category = :category)
			  and (:type is null or s.type = :type)
			  and (:refill is null or s.refill = :refill)
			  and (:present is null or s.present = :present)
			""", countQuery = """
			select count(s) from PartnerService s
			where (:q is null or lower(s.name) like :q or s.serviceId = :exact)
			  and (:category is null or s.category = :category)
			  and (:type is null or s.type = :type)
			  and (:refill is null or s.refill = :refill)
			  and (:present is null or s.present = :present)
			""")
	Page<PartnerService> search(@Param("q") String q, @Param("exact") String exact, @Param("category") String category,
			@Param("type") String type, @Param("refill") Boolean refill, @Param("present") Boolean present,
			Pageable pageable);
}
