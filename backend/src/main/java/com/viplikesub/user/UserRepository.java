package com.viplikesub.user;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long> {

	Optional<User> findByUsername(String username);

	Optional<User> findByEmail(String email);

	boolean existsByUsername(String username);

	boolean existsByEmail(String email);

	boolean existsByRole(Role role);

	long countByRole(Role role);

	/** Danh sách cho admin: lọc theo chuỗi (username / email) và trạng thái khoá, kèm số dư ví. */
	@Query(value = """
			select new com.viplikesub.user.UserRow(u.id, u.username, u.email, u.role, u.tier, u.locked, w.balance, u.createdAt,
			  u.apiAllowed, k.hint)
			from User u join com.viplikesub.wallet.Wallet w on w.userId = u.id
			  left join com.viplikesub.reseller.ApiKey k on k.userId = u.id
			where (:q is null or u.username like :q or u.email like :q)
			  and (:locked is null or u.locked = :locked)
			""", countQuery = """
			select count(u) from User u
			where (:q is null or u.username like :q or u.email like :q)
			  and (:locked is null or u.locked = :locked)
			""")
	Page<UserRow> search(@Param("q") String q, @Param("locked") Boolean locked, Pageable pageable);
}
