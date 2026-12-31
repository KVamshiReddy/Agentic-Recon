package com.agenticrecon.breaks;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * One discrepancy between the ledger and settlement, found by one run.
 *
 * Both sides are stored as they stood at detection time: they are the evidence,
 * and a later run must not be able to quietly change them. A side is null when
 * it is absent (MISSING_SETTLEMENT has no settlement position; MISSING_INTERNAL
 * has no ledger position).
 *
 * Status only changes through {@link #moveTo}, which enforces the
 * {@link BreakStatus} state machine. {@code version} gives optimistic locking,
 * so two operators acting on the same break cannot silently overwrite each other.
 */
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Entity
@Table(name = "breaks")
public class Break {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** The company this row belongs to. Every query filters by it. */
    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "break_id", nullable = false, unique = true)
    private String breakId;

    @Column(name = "run_id", nullable = false)
    private String runId;

    @Column(name = "trade_date", nullable = false)
    private LocalDate tradeDate;

    @Column(name = "symbol", nullable = false)
    private String symbol;

    @Column(name = "internal_position", precision = 38, scale = 18)
    private BigDecimal internalPosition;

    @Column(name = "settlement_position", precision = 38, scale = 18)
    private BigDecimal settlementPosition;

    @Column(name = "difference", nullable = false, precision = 38, scale = 18)
    private BigDecimal difference;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false)
    private BreakCategory category;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private BreakStatus status;

    @Column(name = "detected_at", nullable = false)
    private LocalDateTime detectedAt;

    @Column(name = "resolved_at")
    private LocalDateTime resolvedAt;

    @Column(name = "resolution_note")
    private String resolutionNote;

    /** When the operations check reported this break as ageing. Null until then. */
    @Column(name = "ageing_reported_at")
    private LocalDateTime ageingReportedAt;

    /** When the operations check reported this serious break. Null until then, and for other breaks. */
    @Column(name = "serious_reported_at")
    private LocalDateTime seriousReportedAt;

    /** True when both breaks show the same discrepancy: same kind, same positions. */
    boolean sameDiscrepancyAs(Break other) {
        return symbol.equals(other.symbol)
                && category == other.category
                && samePosition(internalPosition, other.internalPosition)
                && samePosition(settlementPosition, other.settlementPosition);
    }

    private static boolean samePosition(BigDecimal a, BigDecimal b) {
        if (a == null || b == null) {
            return a == null && b == null;
        }
        return a.compareTo(b) == 0;
    }

    /** Takes over from an earlier break what was already reported about it. */
    void carryOverReports(Break earlier) {
        this.ageingReportedAt = earlier.ageingReportedAt;
        this.seriousReportedAt = earlier.seriousReportedAt;
    }

    /**
     * Applies a status change. Callers check {@link BreakStatus#canTransitionTo}
     * first and report a refusal to the user; this is the last line of defence.
     */
    void moveTo(BreakStatus target, String note, LocalDateTime at) {
        if (!status.canTransitionTo(target)) {
            throw new IllegalStateException("Illegal break transition " + status + " -> " + target);
        }
        this.status = target;
        this.resolutionNote = note;
        if (!target.isOpen()) {
            this.resolvedAt = at;
        }
    }

}
