package com.agenticrecon.breaks;

import com.agenticrecon.breaks.BreakClassifier.Classification;
import com.agenticrecon.config.ReconciliationProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BreakClassifierTest {

    private final BreakClassifier classifier = new BreakClassifier(new ReconciliationProperties(
            new BigDecimal("0.005"), new BigDecimal("0.10"), true,
            ZoneId.of("America/New_York"), List.of()));

    @Test
    void exactMatchIsNotABreak() {
        assertThat(classifier.classify(new BigDecimal("2.50000000"), new BigDecimal("2.50"))).isEmpty();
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
        Classification c = classifier.classify(new BigDecimal(internal), new BigDecimal(settled)).orElseThrow();

        assertThat(c.category()).isEqualTo(category);
        assertThat(c.status()).isEqualTo(status);
        assertThat(c.difference()).isEqualByComparingTo(difference);
        assertThat(c.difference().scale()).isEqualTo(8);
    }

    @Test
    void ledgerOnlyIsMissingSettlement() {
        Classification c = classifier.classify(new BigDecimal("1.23456789"), null).orElseThrow();

        assertThat(c.category()).isEqualTo(BreakCategory.MISSING_SETTLEMENT);
        assertThat(c.status()).isEqualTo(BreakStatus.ESCALATED);
        assertThat(c.difference()).isEqualByComparingTo("1.23456789");
    }

    @Test
    void settlementOnlyIsMissingInternal() {
        Classification c = classifier.classify(null, new BigDecimal("10.00")).orElseThrow();

        assertThat(c.category()).isEqualTo(BreakCategory.MISSING_INTERNAL);
        assertThat(c.status()).isEqualTo(BreakStatus.ESCALATED);
        assertThat(c.difference()).isEqualByComparingTo("-10");
    }

    @Test
    void needsAtLeastOneSide() {
        assertThatThrownBy(() -> classifier.classify(null, null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void roundingToleranceCheckIsInclusive() {
        assertThat(classifier.withinRoundingTolerance(new BigDecimal("-0.005"))).isTrue();
        assertThat(classifier.withinRoundingTolerance(new BigDecimal("0.00500001"))).isFalse();
    }

    @Test
    void neverReturnsEmptyForAMissingSide() {
        Optional<Classification> zeroSettlement = classifier.classify(null, new BigDecimal("0.00"));
        assertThat(zeroSettlement).isPresent();
    }

}
