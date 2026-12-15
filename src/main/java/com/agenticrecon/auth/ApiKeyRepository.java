package com.agenticrecon.auth;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ApiKeyRepository extends JpaRepository<ApiKey, Long> {

    Optional<ApiKey> findByKeyHash(String keyHash);

    Optional<ApiKey> findByCompanyIdAndId(Long companyId, Long id);

    boolean existsByCompanyIdAndName(Long companyId, String name);

    List<ApiKey> findByCompanyIdOrderByCreatedAtDesc(Long companyId);

}
