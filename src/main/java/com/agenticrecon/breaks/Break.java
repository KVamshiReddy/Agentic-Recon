package com.agenticrecon.breaks;

import com.agenticrecon.constants.Constants;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One detected discrepancy between the ledger and the settlement record.
 *
 * Both sides of the comparison are stored alongside the difference rather than
 * recomputed later: the positions as they stood at detection time are the
 * evidence, and a re-run must not be able to quietly change them.
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "breaks")
public class Break {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "break_id", nullable = false, unique = true)
    private String breakId;

    @Column(name = "run_id", nullable = false)
    private String runId;

    @Column(name = "symbol", nullable = false)
    private String symbol;

    @Column(name = "internal_position", nullable = false, precision = 18, scale = 8)
    private BigDecimal internalPosition;

    @Column(name = "settlement_position", nullable = false, precision = 18, scale = 2)
    private BigDecimal settlementPosition;

    @Column(name = "difference", nullable = false, precision = 18, scale = 8)
    private BigDecimal difference;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false)
    private Constants.BreakCategory category;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private Constants.BreakStatus status;

    @Column(name = "detected_at", nullable = false)
    private LocalDateTime detectedAt;

    @Column(name = "resolved_at")
    private LocalDateTime resolvedAt;

    @Column(name = "resolution_note")
    private String resolutionNote;

    @PrePersist
    public void prePersist() {
        if (this.detectedAt == null) {
            this.detectedAt = LocalDateTime.now();
        }
    }

}
