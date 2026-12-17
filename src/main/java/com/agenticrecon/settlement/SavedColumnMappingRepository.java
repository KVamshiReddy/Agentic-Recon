package com.agenticrecon.settlement;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface SavedColumnMappingRepository extends JpaRepository<SavedColumnMapping, Long> {

    Optional<SavedColumnMapping> findByCompanyIdAndHeaderSignature(Long companyId, String headerSignature);

}
