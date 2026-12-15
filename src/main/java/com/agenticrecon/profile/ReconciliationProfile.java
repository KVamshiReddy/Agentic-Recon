package com.agenticrecon.profile;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

/**
 * How one firm's reconciliation works: the precision of each side, how the
 * counterparty rounds, and the thresholds that grade a difference.
 *
 * Example: a broker keeping 8 decimal places against a clearing house that
 * settles at 2 decimal places, rounding HALF_UP, has ledgerScale 8,
 * settlementScale 2 and settlementRounding HALF_UP.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "reconciliation_profiles")
public class ReconciliationProfile {

    /** The largest scale a profile may use; the quantity columns are NUMERIC(38, 18). */
    public static final int MAX_SCALE = 18;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** The company this row belongs to. Every query filters by it. */
    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    /** The company's code. Each company has exactly one profile. */
    @Column(name = "code", nullable = false)
    private String code;

    @Column(name = "name", nullable = false)
    private String name;

    /** Decimal places our ledger keeps for a quantity. */
    @Column(name = "ledger_scale", nullable = false)
    private int ledgerScale;

    /** Decimal places the counterparty settles at. */
    @Column(name = "settlement_scale", nullable = false)
    private int settlementScale;

    /** How the counterparty rounds our quantity down to settlementScale. */
    @Enumerated(EnumType.STRING)
    @Column(name = "settlement_rounding", nullable = false)
    private RoundingMode settlementRounding;

    /** |difference| at or below this is a ROUNDING break, safe to auto-resolve. */
    @Column(name = "rounding_threshold", nullable = false)
    private BigDecimal roundingThreshold;

    /** |difference| above this is CRITICAL; between the two is TOLERANCE_EXCEEDED. */
    @Column(name = "critical_threshold", nullable = false)
    private BigDecimal criticalThreshold;

    /** Whether a run auto-resolves its ROUNDING breaks as its last step. */
    @Column(name = "auto_resolve_enabled", nullable = false)
    private boolean autoResolveEnabled;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Column(name = "updated_by", nullable = false)
    private String updatedBy;

    /** The scale differences are computed and shown at: the finer of the two sides. */
    public int compareScale() {
        if (ledgerScale > settlementScale) {
            return ledgerScale;
        }
        return settlementScale;
    }

}
