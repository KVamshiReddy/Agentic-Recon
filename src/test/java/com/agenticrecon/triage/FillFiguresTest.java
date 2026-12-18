package com.agenticrecon.triage;

import com.agenticrecon.ledger.TradeRecord;
import com.agenticrecon.ledger.TradeSide;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FillFiguresTest {

    @Test
    void roundingEachFillSeparatelyAddsUp() {
        // Three fills of 0.334: 1.002 in total, 1.00 rounded once, but 0.33 x 3 = 0.99 rounded one by one.
        List<TradeRecord> fills = List.of(fill("f1", "0.334", "100"), fill("f2", "0.334", "101"),
                fill("f3", "0.334", "102"));

        FillFigures figures = FillFigures.of(fills, 2, RoundingMode.HALF_UP);

        assertThat(figures.ledgerTotal()).isEqualByComparingTo("1.002");
        assertThat(figures.totalRoundedOnce()).isEqualByComparingTo("1.00");
        assertThat(figures.totalIfEachFillRounded()).isEqualByComparingTo("0.99");
        assertThat(figures.possibleDuplicateFillIds()).isEmpty();
    }

    @Test
    void sameSharesAtTheSamePriceLookLikeADuplicate() {
        List<TradeRecord> fills = List.of(fill("f2", "0.50000000", "100.00"), fill("f1", "0.5", "100"),
                fill("f3", "0.5", "101"));

        FillFigures figures = FillFigures.of(fills, 2, RoundingMode.HALF_UP);

        assertThat(figures.possibleDuplicateFillIds()).containsExactly("f1", "f2");
    }

    @Test
    void sellsSubtractAndCancelledFillsDontCount() {
        TradeRecord sell = TradeRecord.builder().fillId("s1").userId("user_1").symbol("AAPL").side(TradeSide.SELL)
                .shares(new BigDecimal("0.40000000")).price(new BigDecimal("100")).notional(BigDecimal.ONE).build();
        TradeRecord cancelled = TradeRecord.builder().fillId("c1").userId("user_1").symbol("AAPL")
                .shares(new BigDecimal("5.00000000")).price(new BigDecimal("100")).notional(BigDecimal.ONE)
                .cancelledAt(LocalDateTime.of(2026, 12, 18, 10, 0)).build();
        // A buy and a sell of the same size at the same price are not duplicates.
        List<TradeRecord> fills = List.of(fill("b1", "1.00000000", "100"), fill("b2", "0.40000000", "100"), sell,
                cancelled);

        FillFigures figures = FillFigures.of(fills, 2, RoundingMode.HALF_UP);

        assertThat(figures.ledgerTotal()).isEqualByComparingTo("1.00");
        assertThat(figures.possibleDuplicateFillIds()).isEmpty();
    }

    @Test
    void noFillsGiveZero() {
        FillFigures figures = FillFigures.of(List.of(), 2, RoundingMode.DOWN);

        assertThat(figures.ledgerTotal()).isEqualByComparingTo("0");
        assertThat(figures.totalIfEachFillRounded()).isEqualByComparingTo("0");
    }

    private static TradeRecord fill(String fillId, String shares, String price) {
        return TradeRecord.builder().fillId(fillId).userId("user_1").symbol("AAPL")
                .shares(new BigDecimal(shares)).price(new BigDecimal(price)).notional(BigDecimal.ONE).build();
    }

}
