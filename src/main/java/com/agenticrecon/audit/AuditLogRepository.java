package com.agenticrecon.audit;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    List<AuditLog> findByCompanyIdAndEntityTypeAndEntityIdOrderByIdAsc(Long companyId, String entityType,
                                                                       String entityId);

}
