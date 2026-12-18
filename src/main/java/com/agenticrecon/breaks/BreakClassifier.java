package com.agenticrecon.breaks;

import com.agenticrecon.common.Decimals;
import com.agenticrecon.profile.ReconciliationProfile;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * Decides whether a symbol's two positions disagree and, if so, how badly.
 * A pure function of its inputs and the profile's thresholds.
 *
 * <pre>
 *   |diff| == 0                    no break
 *   |diff| <= roundingThreshold    ROUNDING            DETECTED   (auto-resolvable)
 *   |diff| <= criticalThreshold    TOLERANCE_EXCEEDED  UNDER_REVIEW
 *   |diff| >  criticalThreshold    CRITICAL            ESCALATED
 *   no settlement position         MISSING_SETTLEMENT  ESCALATED
 *   no ledger position             MISSING_INTERNAL    ESCALATED
 * </pre>
 *
 * A side of exactly zero with nothing on the other side is no break: buys and
 * sells that net to nothing leave nothing to settle, and a settled zero has
 * nothing to match in the ledger. Positions may be negative (more sold than
 * bought); only the size of the difference counts.
 *
 * The difference is ledger minus settlement, computed exactly (no rounding)
 * and shown with at least the profile's compare scale: the finer of the
 * ledger and settlement scales. For an 8dp ledger against 2dp settlement
 * that is 8 decimal places.
 */
@Component
public class BreakClassifier {

    public record Classification(BreakCategory category, BreakStatus status,
                                 BigDecimal difference, String note) {
    }

    /**
     * @param internal ledger position, or null if the ledger has none
     * @param settled  settlement position, or null if settlement has none
     * @param profile  supplies the thresholds and the scales
     */
    public Optional<Classification> classify(BigDecimal internal, BigDecimal settled, ReconciliationProfile profile) {
        if (internal == null && settled == null) {
            throw new IllegalArgumentException("At least one side must be present");
        }

        if (settled == null && internal.signum() == 0) {
            return Optional.empty();
        }
        if (internal == null && settled.signum() == 0) {
            return Optional.empty();
        }

        BigDecimal difference = difference(internal, settled, profile);
        String roundingThreshold = profile.getRoundingThreshold().stripTrailingZeros().toPlainString();
        String criticalThreshold = profile.getCriticalThreshold().stripTrailingZeros().toPlainString();

        if (settled == null) {
            return Optional.of(new Classification(BreakCategory.MISSING_SETTLEMENT, BreakStatus.ESCALATED,
                    difference, "Ledger position " + Decimals.format(internal, profile.getLedgerScale())
                    + " has no settlement record. Possible failed settlement submission."));
        }
        if (internal == null) {
            return Optional.of(new Classification(BreakCategory.MISSING_INTERNAL, BreakStatus.ESCALATED,
                    difference, "Settlement position " + Decimals.format(settled, profile.getSettlementScale())
                    + " has no ledger trades. Possible lost or misrouted fill."));
        }

        BigDecimal magnitude = difference.abs();
        if (magnitude.signum() == 0) {
            return Optional.empty();
        }
        if (magnitude.compareTo(profile.getRoundingThreshold()) <= 0) {
            return Optional.of(new Classification(BreakCategory.ROUNDING, BreakStatus.DETECTED, difference,
                    "Difference " + magnitude.toPlainString() + " is within the rounding tolerance "
                            + roundingThreshold + ". Eligible for auto-resolution."));
        }
        if (magnitude.compareTo(profile.getCriticalThreshold()) <= 0) {
            return Optional.of(new Classification(BreakCategory.TOLERANCE_EXCEEDED, BreakStatus.UNDER_REVIEW,
                    difference, "Difference " + magnitude.toPlainString() + " exceeds the rounding tolerance "
                    + roundingThreshold + " but not the critical threshold "
                    + criticalThreshold + ". Queued for review."));
        }
        return Optional.of(new Classification(BreakCategory.CRITICAL, BreakStatus.ESCALATED, difference,
                "Difference " + magnitude.toPlainString() + " exceeds the critical threshold "
                        + criticalThreshold + ". Escalated."));
    }

    /** Ledger minus settlement, treating an absent side as zero. Never rounded. */
    public BigDecimal difference(BigDecimal internal, BigDecimal settled, ReconciliationProfile profile) {
        BigDecimal ledgerSide = BigDecimal.ZERO;
        if (internal != null) {
            ledgerSide = internal;
        }
        BigDecimal settledSide = BigDecimal.ZERO;
        if (settled != null) {
            settledSide = settled;
        }
        return Decimals.withMinScale(ledgerSide.subtract(settledSide), profile.compareScale());
    }

    public boolean withinRoundingTolerance(BigDecimal difference, ReconciliationProfile profile) {
        return difference.abs().compareTo(profile.getRoundingThreshold()) <= 0;
    }

}
