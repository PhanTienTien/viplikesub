package com.viplikesub.catalog;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface WebCategoryRepository extends JpaRepository<WebCategory, Long> {

	List<WebCategory> findAllByOrderBySortOrderAscIdAsc();
}
