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

import java.math.BigDecimal;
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

    /** The company this row belongs to. Every query filters by it. */
    @Column(name = "company_id", nullable = false)
    private Long companyId;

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

    /** When the operations check reported this failed run. Null until then. */
    @Column(name = "failure_reported_at")
    private LocalDateTime failureReportedAt;

    // A copy of the profile settings this run used, so the run stays explainable
    // after the profile changes. Null for runs made before profiles existed.

    @Column(name = "profile_code")
    private String profileCode;

    @Column(name = "ledger_scale")
    private Integer ledgerScale;

    @Column(name = "settlement_scale")
    private Integer settlementScale;

    @Column(name = "rounding_threshold", precision = 38, scale = 18)
    private BigDecimal roundingThreshold;

    @Column(name = "critical_threshold", precision = 38, scale = 18)
    private BigDecimal criticalThreshold;

}
