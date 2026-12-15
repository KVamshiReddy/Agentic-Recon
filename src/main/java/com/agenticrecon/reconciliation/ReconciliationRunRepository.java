package com.agenticrecon.reconciliation;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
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

    Optional<ReconciliationRun> findFirstByCompanyIdAndTradeDateOrderByIdDesc(Long companyId, LocalDate tradeDate);

}
