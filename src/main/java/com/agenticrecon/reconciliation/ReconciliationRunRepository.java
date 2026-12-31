package com.agenticrecon.reconciliation;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface ReconciliationRunRepository extends JpaRepository<ReconciliationRun, Long> {

    /** Run ids are unique across companies. Only for the engine's own bookkeeping; requests use the company's lookup. */
    Optional<ReconciliationRun> findByRunId(String runId);

    Optional<ReconciliationRun> findByCompanyIdAndRunId(Long companyId, String runId);

    Page<ReconciliationRun> findByCompanyId(Long companyId, Pageable pageable);

    Page<ReconciliationRun> findByCompanyIdAndTradeDate(Long companyId, LocalDate tradeDate, Pageable pageable);

    /** Across every company: used at startup to fail runs a shutdown cut off. */
    List<ReconciliationRun> findByStatus(RunStatus status);

    /** Across every company: runs in this status that the operations check has not reported yet. */
    List<ReconciliationRun> findByStatusAndFailureReportedAtIsNullOrderByIdAsc(RunStatus status);

    /** Remembers that this failed run was reported. */
    @Transactional
    @Modifying
    @Query("UPDATE ReconciliationRun r SET r.failureReportedAt = :at WHERE r.id = :id")
    void markFailureReported(@Param("id") Long id, @Param("at") LocalDateTime at);

    boolean existsByCompanyIdAndTradeDateAndStatus(Long companyId, LocalDate tradeDate, RunStatus status);

    Optional<ReconciliationRun> findFirstByCompanyIdAndTradeDateAndStatusOrderByIdDesc(
            Long companyId, LocalDate tradeDate, RunStatus status);

    Optional<ReconciliationRun> findFirstByCompanyIdAndTradeDateOrderByIdDesc(Long companyId, LocalDate tradeDate);

}
