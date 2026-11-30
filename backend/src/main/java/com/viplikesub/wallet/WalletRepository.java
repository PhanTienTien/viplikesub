package com.viplikesub.wallet;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

public interface WalletRepository extends JpaRepository<Wallet, Long> {

	/** SELECT ... FOR UPDATE: mọi thay đổi số dư phải đi qua khoá này. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select w from Wallet w where w.userId = :userId")
	Optional<Wallet> lockByUserId(@Param("userId") Long userId);
}
