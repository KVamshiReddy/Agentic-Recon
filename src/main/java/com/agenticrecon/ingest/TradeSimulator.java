package com.agenticrecon.ingest;

import com.agenticrecon.ledger.LedgerService;
import com.agenticrecon.ledger.LedgerService.RecordResult;
import com.agenticrecon.ledger.TradeEvent;
import com.agenticrecon.ledger.TradeSide;
import com.agenticrecon.profile.ProfileService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Generates notional-denominated fractional fills and records them in the ledger.
 *
 * A real fill arrives as "$50 of AAPL", not "0.26 shares": the share count is
 * derived, and that division at the ledger's precision is what makes the quantity
 * impossible to represent at the coarser precision the clearing house settles
 * on. Reproducing that order of operations is the whole point of the simulator.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TradeSimulator {

    record Instrument(String symbol, BigDecimal price) {
    }

    /** Alphabetical, so fault injection (which picks symbols in order) is predictable. */
    static final List<Instrument> INSTRUMENTS = List.of(
            new Instrument("AAPL", new BigDecimal("189.45")),
            new Instrument("AMD", new BigDecimal("168.50")),
            new Instrument("AMZN", new BigDecimal("192.30")),
            new Instrument("GOOGL", new BigDecimal("178.90")),
            new Instrument("INTC", new BigDecimal("42.30")),
            new Instrument("META", new BigDecimal("512.40")),
            new Instrument("MSFT", new BigDecimal("415.60")),
            new Instrument("NFLX", new BigDecimal("645.30")),
            new Instrument("NVDA", new BigDecimal("875.20")),
            new Instrument("TSLA", new BigDecimal("248.73"))
    );

    private final LedgerService ledgerService;
    private final ProfileService profileService;

    /** Records {@code count} random fills; each is a sell with a chance of {@code sellPercent} in 100. */
    public SimulationResult simulate(Long companyId, int count, LocalDate tradeDate, int sellPercent) {
        int ledgerScale = profileService.current(companyId).getLedgerScale();
        int recorded = 0;
        for (int i = 0; i < count; i++) {
            TradeEvent fill = randomFill(companyId, tradeDate, ledgerScale, sellPercent);
            if (ledgerService.record(fill) == RecordResult.RECORDED) {
                recorded++;
            }
        }
        log.info("Simulated {} fills for {} ({} recorded)", count, tradeDate, recorded);
        return new SimulationResult(tradeDate, count, recorded, count - recorded);
    }

    private TradeEvent randomFill(Long companyId, LocalDate tradeDate, int ledgerScale, int sellPercent) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Instrument instrument = INSTRUMENTS.get(random.nextInt(INSTRUMENTS.size()));

        // Dollar amounts are whole cents; the share quantity carries the ledger's precision.
        BigDecimal notional = BigDecimal.valueOf(random.nextLong(100, 50_000), 2);
        BigDecimal shares = notional.divide(instrument.price(), ledgerScale, RoundingMode.HALF_UP);
        // A coarse ledger (e.g. whole shares) can round a small order to nothing.
        // Record the smallest quantity the ledger can hold instead.
        if (shares.signum() == 0) {
            shares = BigDecimal.ONE.movePointLeft(ledgerScale);
        }

        TradeSide side = TradeSide.BUY;
        if (random.nextInt(100) < sellPercent) {
            side = TradeSide.SELL;
        }

        return new TradeEvent(
                companyId,
                "fill_" + UUID.randomUUID(),
                "user_" + random.nextInt(1000, 10_000),
                instrument.symbol(),
                side,
                shares,
                instrument.price(),
                notional,
                tradeDate);
    }

}
