package com.viplikesub.auth;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LoginHistoryRepository extends JpaRepository<LoginHistory, Long> {

	Page<LoginHistory> findByUserId(Long userId, Pageable pageable);

	Optional<LoginHistory> findFirstByUserIdOrderByIdDesc(Long userId);

	/** Dòng cho trang admin: lịch sử + tên đăng nhập. */
	record Row(LoginHistory entry, String username) {
	}

	/** q rỗng = tất cả; ngược lại lọc theo tên đăng nhập (chứa) hoặc IP (bắt đầu bằng). */
	@Query(value = "select new com.viplikesub.auth.LoginHistoryRepository$Row(h, u.username) from LoginHistory h, User u "
			+ "where u.id = h.userId and (:q = '' or lower(u.username) like concat('%', :q, '%') or h.ip like concat(:q, '%')) "
			+ "order by h.id desc",
			countQuery = "select count(h) from LoginHistory h, User u where u.id = h.userId "
					+ "and (:q = '' or lower(u.username) like concat('%', :q, '%') or h.ip like concat(:q, '%'))")
	Page<Row> search(@Param("q") String q, Pageable pageable);

	@Query("select h.id from LoginHistory h where h.createdAt < :before order by h.id")
	List<Long> idsOlderThan(@Param("before") LocalDateTime before, Pageable limit);

	@Modifying
	@Query("delete from LoginHistory h where h.id in :ids")
	int deleteByIds(@Param("ids") List<Long> ids);
}
