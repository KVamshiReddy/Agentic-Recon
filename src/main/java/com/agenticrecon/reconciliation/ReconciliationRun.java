package com.agenticrecon.reconciliation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * One row per engine execution: RUNNING when it starts, then COMPLETED or FAILED.
 * Breaks reference their run, so this table is what answers "what did the engine
 * find, and when" after the fact.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "reconciliation_runs")
public class ReconciliationRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "run_id", nullable = false, unique = true)
    private String runId;

    @Column(name = "trade_date", nullable = false)
    private LocalDate tradeDate;

    @Column(name = "settlement_date", nullable = false)
    private LocalDate settlementDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private RunStatus status;

    @Column(name = "symbols_compared")
    private Integer symbolsCompared;

    @Column(name = "breaks_detected")
    private Integer breaksDetected;

    @Column(name = "rounding_breaks")
    private Integer roundingBreaks;

    @Column(name = "tolerance_breaks")
    private Integer toleranceBreaks;

    @Column(name = "critical_breaks")
    private Integer criticalBreaks;

    @Column(name = "missing_breaks")
    private Integer missingBreaks;

    @Column(name = "auto_resolved")
    private Integer autoResolved;

    @Column(name = "superseded")
    private Integer superseded;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt;

    /** Null while the run is in progress. */
    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @Column(name = "duration_ms")
    private Long durationMs;

    @Column(name = "failure_reason")
    private String failureReason;

}
