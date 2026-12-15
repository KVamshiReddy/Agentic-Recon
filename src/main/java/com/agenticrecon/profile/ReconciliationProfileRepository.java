package com.agenticrecon.profile;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ReconciliationProfileRepository extends JpaRepository<ReconciliationProfile, Long> {

    Optional<ReconciliationProfile> findByCompanyId(Long companyId);

}
