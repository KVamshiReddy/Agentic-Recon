package com.agenticrecon.ingest;

import com.agenticrecon.ledger.LedgerService;
import com.agenticrecon.ledger.TradeEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Generates notional-denominated fractional fills and hands them straight to
 * the ledger.
 *
 * A real fill arrives as "$50 of AAPL", not "0.26 shares" — the share count is
 * derived, and that division at 8dp is what makes the quantity un-representable
 * at the 2dp the clearing house settles on. Reproducing that order of
 * operations is the whole point of the simulator.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TradeSimulator {

    private static final Map<String, BigDecimal> PRICES = Map.of(
            "TSLA", new BigDecimal("248.73"),
            "AAPL", new BigDecimal("189.45"),
            "NVDA", new BigDecimal("875.20"),
            "MSFT", new BigDecimal("415.60"),
            "AMZN", new BigDecimal("192.30"),
            "GOOGL", new BigDecimal("178.90"),
            "META", new BigDecimal("512.40"),
            "NFLX", new BigDecimal("645.30"),
            "AMD", new BigDecimal("168.50"),
            "INTC", new BigDecimal("42.30")
    );

    private static final List<String> SYMBOLS = List.copyOf(PRICES.keySet());

    private final LedgerService ledgerService;

    public TradeEvent simulateOne(LocalDate tradeDate) {
        String symbol = SYMBOLS.get(ThreadLocalRandom.current().nextInt(SYMBOLS.size()));
        BigDecimal price = PRICES.get(symbol);

        BigDecimal notional = BigDecimal
                .valueOf(ThreadLocalRandom.current().nextDouble(1.0, 500.0))
                .setScale(8, RoundingMode.HALF_UP);

        BigDecimal shares = notional.divide(price, 8, RoundingMode.HALF_UP);

        TradeEvent event = TradeEvent.builder()
                .fillId("fill_" + UUID.randomUUID())
                .userId("user_" + ThreadLocalRandom.current().nextInt(1000, 9999))
                .symbol(symbol)
                .shares(shares)
                .price(price)
                .notional(notional)
                .tradeDate(tradeDate)
                .build();

        ledgerService.processTradeEvent(event);
        return event;
    }

    public int simulateBatch(int count, LocalDate tradeDate) {
        log.info("Simulating {} fills for {}", count, tradeDate);
        for (int i = 0; i < count; i++) {
            simulateOne(tradeDate);
        }
        return count;
    }

}
