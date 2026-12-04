package com.viplikesub.reseller;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ApiKeyRepository extends JpaRepository<ApiKey, Long> {

	Optional<ApiKey> findByUserId(Long userId);

	Optional<ApiKey> findByKeyHash(String keyHash);
}
