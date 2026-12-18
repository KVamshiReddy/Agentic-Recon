package com.agenticrecon.breaks;

import com.agenticrecon.breaks.BreakClassifier.Classification;
import com.agenticrecon.profile.ReconciliationProfile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BreakClassifierTest {

    private final BreakClassifier classifier = new BreakClassifier();

    /** The default profile: 8dp ledger, 2dp settlement. */
    private final ReconciliationProfile profile = profile(8, 2, "0.005", "0.10");

    static ReconciliationProfile profile(int ledgerScale, int settlementScale, String rounding, String critical) {
        return ReconciliationProfile.builder()
                .code("TEST")
                .ledgerScale(ledgerScale)
                .settlementScale(settlementScale)
                .settlementRounding(RoundingMode.HALF_UP)
                .roundingThreshold(new BigDecimal(rounding))
                .criticalThreshold(new BigDecimal(critical))
                .autoResolveEnabled(true)
                .build();
    }

    @Test
    void exactMatchIsNotABreak() {
        assertThat(classifier.classify(new BigDecimal("2.50000000"), new BigDecimal("2.50"), profile)).isEmpty();
    }

    @ParameterizedTest(name = "ledger {0} vs settled {1} -> {2}")
    @CsvSource({
            // just inside, at and beyond the rounding threshold (0.005)
            "2.82036185, 2.82, ROUNDING,           DETECTED,     0.00036185",
            "2.81500000, 2.82, ROUNDING,           DETECTED,     -0.00500000",
            "2.82500000, 2.82, ROUNDING,           DETECTED,     0.00500000",
            "2.82500001, 2.82, TOLERANCE_EXCEEDED, UNDER_REVIEW, 0.00500001",
            // at and beyond the critical threshold (0.10)
            "2.92000000, 2.82, TOLERANCE_EXCEEDED, UNDER_REVIEW, 0.10000000",
            "2.92000001, 2.82, CRITICAL,           ESCALATED,    0.10000001",
            "1.00000000, 3.00, CRITICAL,           ESCALATED,    -2.00000000"
    })
    void classifiesByMagnitudeOfDifference(String internal, String settled,
                                           BreakCategory category, BreakStatus status, String difference) {
        Classification c = classifier.classify(new BigDecimal(internal), new BigDecimal(settled), profile).orElseThrow();

        assertThat(c.category()).isEqualTo(category);
        assertThat(c.status()).isEqualTo(status);
        assertThat(c.difference()).isEqualByComparingTo(difference);
        assertThat(c.difference().scale()).isEqualTo(8);
    }

    @Test
    void ledgerOnlyIsMissingSettlement() {
        Classification c = classifier.classify(new BigDecimal("1.23456789"), null, profile).orElseThrow();

        assertThat(c.category()).isEqualTo(BreakCategory.MISSING_SETTLEMENT);
        assertThat(c.status()).isEqualTo(BreakStatus.ESCALATED);
        assertThat(c.difference()).isEqualByComparingTo("1.23456789");
    }

    @Test
    void settlementOnlyIsMissingInternal() {
        Classification c = classifier.classify(null, new BigDecimal("10.00"), profile).orElseThrow();

        assertThat(c.category()).isEqualTo(BreakCategory.MISSING_INTERNAL);
        assertThat(c.status()).isEqualTo(BreakStatus.ESCALATED);
        assertThat(c.difference()).isEqualByComparingTo("-10");
    }

    @Test
    void needsAtLeastOneSide() {
        assertThatThrownBy(() -> classifier.classify(null, null, profile)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void roundingToleranceCheckIsInclusive() {
        assertThat(classifier.withinRoundingTolerance(new BigDecimal("-0.005"), profile)).isTrue();
        assertThat(classifier.withinRoundingTolerance(new BigDecimal("0.00500001"), profile)).isFalse();
    }

    @Test
    void zeroAgainstNothingIsNotABreak() {
        // Buys and sells that net to nothing leave nothing to settle.
        assertThat(classifier.classify(new BigDecimal("0E-8"), null, profile)).isEmpty();
        // A settled zero has nothing to match in the ledger.
        assertThat(classifier.classify(null, new BigDecimal("0.00"), profile)).isEmpty();
    }

    @Test
    void aMissingSideWithAQuantityIsStillABreak() {
        Optional<Classification> settledOnly = classifier.classify(null, new BigDecimal("0.01"), profile);
        assertThat(settledOnly.orElseThrow().category()).isEqualTo(BreakCategory.MISSING_INTERNAL);
        Optional<Classification> soldOnly = classifier.classify(new BigDecimal("-0.50000000"), null, profile);
        assertThat(soldOnly.orElseThrow().category()).isEqualTo(BreakCategory.MISSING_SETTLEMENT);
    }

    @Test
    void netSoldPositionsCompareLikeAnyOther() {
        Classification c = classifier.classify(new BigDecimal("-0.26392188"), new BigDecimal("-0.26"), profile)
                .orElseThrow();
        assertThat(c.category()).isEqualTo(BreakCategory.ROUNDING);
        assertThat(c.difference()).isEqualByComparingTo("-0.00392188");
    }

    @Test
    void sixDecimalLedgerShowsDifferencesAtSixPlaces() {
        ReconciliationProfile sixDp = profile(6, 2, "0.005", "0.10");

        Classification c = classifier.classify(new BigDecimal("2.823333"), new BigDecimal("2.82"), sixDp).orElseThrow();

        assertThat(c.category()).isEqualTo(BreakCategory.ROUNDING);
        assertThat(c.difference().toPlainString()).isEqualTo("0.003333");
    }

    @Test
    void wholeShareSettlementUsesItsOwnThresholds() {
        ReconciliationProfile wholeShares = profile(4, 0, "0.5", "2");

        Classification rounding = classifier.classify(new BigDecimal("3.4000"), new BigDecimal("3"), wholeShares)
                .orElseThrow();
        Classification tolerance = classifier.classify(new BigDecimal("4.5000"), new BigDecimal("3"), wholeShares)
                .orElseThrow();
        Classification critical = classifier.classify(new BigDecimal("5.0001"), new BigDecimal("3"), wholeShares)
                .orElseThrow();

        assertThat(rounding.category()).isEqualTo(BreakCategory.ROUNDING);
        assertThat(rounding.difference().toPlainString()).isEqualTo("0.4000");
        assertThat(tolerance.category()).isEqualTo(BreakCategory.TOLERANCE_EXCEEDED);
        assertThat(critical.category()).isEqualTo(BreakCategory.CRITICAL);
    }

    @Test
    void settlementFinerThanTheLedgerComparesAtTheSettlementScale() {
        ReconciliationProfile coarseLedger = profile(2, 4, "0.005", "0.10");

        Classification c = classifier.classify(new BigDecimal("1.25"), new BigDecimal("1.2475"), coarseLedger)
                .orElseThrow();

        assertThat(c.difference().toPlainString()).isEqualTo("0.0025");
    }

    @Test
    void differenceIsNeverRounded() {
        // Data recorded at 8dp, then the profile is changed to 6dp: nothing is lost.
        ReconciliationProfile sixDp = profile(6, 2, "0.005", "0.10");

        BigDecimal difference = classifier.difference(new BigDecimal("1.00000001"), new BigDecimal("1.00"), sixDp);

        assertThat(difference.toPlainString()).isEqualTo("0.00000001");
    }

}
