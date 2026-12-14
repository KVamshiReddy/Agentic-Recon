package com.agenticrecon.reconciliation;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ReconciliationRunRepository extends JpaRepository<ReconciliationRun, Long> {

    Optional<ReconciliationRun> findByRunId(String runId);

    Page<ReconciliationRun> findByTradeDate(LocalDate tradeDate, Pageable pageable);

    List<ReconciliationRun> findByStatus(RunStatus status);

    Optional<ReconciliationRun> findFirstByTradeDateOrderByIdDesc(LocalDate tradeDate);

}
