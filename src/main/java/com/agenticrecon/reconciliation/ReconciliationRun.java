package com.agenticrecon.reconciliation;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * One row per engine execution: RUNNING on start, then COMPLETED or FAILED.
 *
 * Breaks reference their run_id, so this table is what lets you answer "what
 * did the engine know, and when" after the fact.
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "reconciliation_runs")
public class ReconciliationRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "run_id", nullable = false, unique = true)
    private String runId;

    @Column(name = "run_date", nullable = false)
    private LocalDate runDate;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "total_symbols")
    private Integer totalSymbols;

    @Column(name = "symbols_processed")
    private Integer symbolsProcessed;

    @Column(name = "breaks_detected")
    private Integer breaksDetected;

    @Column(name = "auto_resolved")
    private Integer autoResolved;

    @Column(name = "escalated")
    private Integer escalated;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt;

    /** Null while the run is in flight. */
    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @Column(name = "duration_ms")
    private Long durationMs;

}
