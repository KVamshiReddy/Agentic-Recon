package com.agenticrecon.breaks;

import com.agenticrecon.common.Decimals;
import com.agenticrecon.config.ReconciliationProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * Decides whether a symbol's two positions disagree and, if so, how badly.
 * A pure function of its inputs and the configured thresholds.
 *
 * <pre>
 *   |diff| == 0                          no break
 *   |diff| <= rounding-threshold         ROUNDING            DETECTED   (auto-resolvable)
 *   |diff| <= critical-break-threshold   TOLERANCE_EXCEEDED  UNDER_REVIEW
 *   |diff| >  critical-break-threshold   CRITICAL            ESCALATED
 *   no settlement position               MISSING_SETTLEMENT  ESCALATED
 *   no ledger position                   MISSING_INTERNAL    ESCALATED
 * </pre>
 *
 * The difference is ledger minus settlement, computed at 8dp: the settled side
 * is widened to 8dp first, so the result keeps full precision.
 */
@Component
public class BreakClassifier {

    public record Classification(BreakCategory category, BreakStatus status,
                                 BigDecimal difference, String note) {
    }

    private final BigDecimal roundingThreshold;
    private final BigDecimal criticalThreshold;

    public BreakClassifier(ReconciliationProperties properties) {
        this.roundingThreshold = properties.roundingThreshold();
        this.criticalThreshold = properties.criticalBreakThreshold();
    }

    /**
     * @param internal ledger position at 8dp, or null if the ledger has none
     * @param settled  settlement position at 2dp, or null if settlement has none
     */
    public Optional<Classification> classify(BigDecimal internal, BigDecimal settled) {
        if (internal == null && settled == null) {
            throw new IllegalArgumentException("At least one side must be present");
        }

        BigDecimal difference = Decimals.toLedgerScale(internal == null ? BigDecimal.ZERO : internal)
                .subtract(Decimals.toLedgerScale(settled == null ? BigDecimal.ZERO : settled));

        if (settled == null) {
            return Optional.of(new Classification(BreakCategory.MISSING_SETTLEMENT, BreakStatus.ESCALATED,
                    difference, "Ledger position " + internal.toPlainString()
                    + " has no settlement record. Possible failed settlement submission."));
        }
        if (internal == null) {
            return Optional.of(new Classification(BreakCategory.MISSING_INTERNAL, BreakStatus.ESCALATED,
                    difference, "Settlement position " + settled.toPlainString()
                    + " has no ledger trades. Possible lost or misrouted fill."));
        }

        BigDecimal magnitude = difference.abs();

        if (magnitude.signum() == 0) {
            return Optional.empty();
        }
        if (magnitude.compareTo(roundingThreshold) <= 0) {
            return Optional.of(new Classification(BreakCategory.ROUNDING, BreakStatus.DETECTED, difference,
                    "Difference " + magnitude.toPlainString() + " is within the rounding tolerance "
                            + roundingThreshold.toPlainString() + ". Eligible for auto-resolution."));
        }
        if (magnitude.compareTo(criticalThreshold) <= 0) {
            return Optional.of(new Classification(BreakCategory.TOLERANCE_EXCEEDED, BreakStatus.UNDER_REVIEW,
                    difference, "Difference " + magnitude.toPlainString() + " exceeds the rounding tolerance "
                    + roundingThreshold.toPlainString() + " but not the critical threshold "
                    + criticalThreshold.toPlainString() + ". Queued for review."));
        }
        return Optional.of(new Classification(BreakCategory.CRITICAL, BreakStatus.ESCALATED, difference,
                "Difference " + magnitude.toPlainString() + " exceeds the critical threshold "
                        + criticalThreshold.toPlainString() + ". Escalated."));
    }

    public boolean withinRoundingTolerance(BigDecimal difference) {
        return difference.abs().compareTo(roundingThreshold) <= 0;
    }

}
