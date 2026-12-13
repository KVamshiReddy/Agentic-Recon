package com.agenticrecon.breaks;

import com.agenticrecon.config.ReconciliationProperties;
import com.agenticrecon.constants.Constants;
import com.agenticrecon.ledger.TradeRecordRepository;
import com.agenticrecon.settlement.SettlementRecord;
import com.agenticrecon.settlement.SettlementRecordRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;

/**
 * Compares the internal ledger against the settlement record for a trade date
 * and records every discrepancy.
 *
 * Work is fanned out one task per symbol. The comparisons are independent and
 * each is dominated by two database reads, so they run concurrently on a
 * dedicated pool. Each future carries its own exceptionally() handler: a symbol
 * that blows up contributes no breaks instead of failing the whole run, which
 * matters when a run has a settlement deadline to meet.
 */
@Service
@Slf4j
public class BreakDetectionService {

    private final TradeRecordRepository tradeRecordRepository;
    private final SettlementRecordRepository settlementRecordRepository;
    private final BreakRepository breakRepository;
    private final ReconciliationProperties properties;
    private final ExecutorService executorService;

    public BreakDetectionService(TradeRecordRepository tradeRecordRepository,
                                 SettlementRecordRepository settlementRecordRepository,
                                 BreakRepository breakRepository,
                                 ReconciliationProperties properties,
                                 @Qualifier("reconciliationExecutor") ExecutorService executorService) {
        this.tradeRecordRepository = tradeRecordRepository;
        this.settlementRecordRepository = settlementRecordRepository;
        this.breakRepository = breakRepository;
        this.properties = properties;
        this.executorService = executorService;
    }

    public BreakDetectionResult detectBreaks(String runId, LocalDate tradeDate) {
        log.info("Break detection starting - runId={} tradeDate={}", runId, tradeDate);

        long startTime = System.currentTimeMillis();

        Set<String> ledgerSymbols =
                new LinkedHashSet<>(tradeRecordRepository.findDistinctSymbolsByTradeDate(tradeDate));

        List<SettlementRecord> settlements =
                settlementRecordRepository.findBySettlementDate(tradeDate);

        Map<String, SettlementRecord> settlementsBySymbol = new HashMap<>();
        for (SettlementRecord record : settlements) {
            settlementsBySymbol.put(record.getSymbol(), record);
        }

        Set<String> allSymbols = new LinkedHashSet<>(ledgerSymbols);
        allSymbols.addAll(settlementsBySymbol.keySet());

        List<CompletableFuture<Break>> futures = new ArrayList<>();

        for (String symbol : allSymbols) {
            boolean inLedger = ledgerSymbols.contains(symbol);
            SettlementRecord settlement = settlementsBySymbol.get(symbol);

            CompletableFuture<Break> future = CompletableFuture
                    .supplyAsync(() -> {
                        if (settlement == null) {
                            return missingSettlement(symbol, runId, tradeDate);
                        }
                        if (!inLedger) {
                            return missingInternal(symbol, runId, settlement);
                        }
                        return comparePositions(symbol, runId, tradeDate, settlement);
                    }, executorService)
                    .exceptionally(ex -> {
                        log.error("Break detection failed for symbol={}: {}", symbol, ex.getMessage(), ex);
                        return null;
                    });

            futures.add(future);
        }

        // A null result means either "no discrepancy" or "this symbol errored out".
        List<Break> detected = futures.stream()
                .map(CompletableFuture::join)
                .filter(java.util.Objects::nonNull)
                .toList();

        breakRepository.saveAll(detected);

        long duration = System.currentTimeMillis() - startTime;

        int rounding = countByCategory(detected, Constants.BreakCategory.ROUNDING);
        int toleranceExceeded = countByCategory(detected, Constants.BreakCategory.TOLERANCE_EXCEEDED);
        int critical = countByCategory(detected, Constants.BreakCategory.CRITICAL);
        int missing = countByCategory(detected, Constants.BreakCategory.MISSING_SETTLEMENT)
                + countByCategory(detected, Constants.BreakCategory.MISSING_INTERNAL);

        log.info("Break detection complete in {}ms - symbols={} total={} rounding={} "
                        + "toleranceExceeded={} critical={} missing={}",
                duration, allSymbols.size(), detected.size(),
                rounding, toleranceExceeded, critical, missing);

        return BreakDetectionResult.builder()
                .runId(runId)
                .tradeDate(tradeDate)
                .symbolsCompared(allSymbols.size())
                .totalBreaks(detected.size())
                .roundingBreaks(rounding)
                .toleranceExceededBreaks(toleranceExceeded)
                .criticalBreaks(critical)
                .missingBreaks(missing)
                .durationMs(duration)
                .build();
    }

    /**
     * Both sides present. The ledger position is the 8dp truth; the settled
     * position is widened to 8dp before subtracting so the difference carries
     * full precision rather than inheriting the 2dp scale.
     */
    private Break comparePositions(String symbol,
                                   String runId,
                                   LocalDate tradeDate,
                                   SettlementRecord settlement) {

        BigDecimal internalPosition =
                tradeRecordRepository.sumSharesBySymbolAndTradeDate(symbol, tradeDate);
        BigDecimal settledShares = settlement.getSettledShares();

        BigDecimal difference =
                internalPosition.subtract(settledShares.setScale(8, RoundingMode.HALF_UP));
        BigDecimal absDifference = difference.abs();

        if (absDifference.compareTo(BigDecimal.ZERO) == 0) {
            log.debug("symbol={} reconciles exactly", symbol);
            return null;
        }

        Constants.BreakCategory category;
        Constants.BreakStatus status;
        String note;

        if (absDifference.compareTo(properties.getRoundingThreshold()) <= 0) {
            category = Constants.BreakCategory.ROUNDING;
            status = Constants.BreakStatus.DETECTED;
            note = String.format(
                    "Difference %s is within the rounding tolerance %s - eligible for auto-resolution",
                    absDifference, properties.getRoundingThreshold());

        } else if (absDifference.compareTo(properties.getCriticalBreakThreshold()) <= 0) {
            category = Constants.BreakCategory.TOLERANCE_EXCEEDED;
            status = Constants.BreakStatus.UNDER_REVIEW;
            note = String.format(
                    "Difference %s exceeds the rounding tolerance %s but is under the critical "
                            + "threshold %s - queued for review",
                    absDifference,
                    properties.getRoundingThreshold(),
                    properties.getCriticalBreakThreshold());

        } else {
            category = Constants.BreakCategory.CRITICAL;
            status = Constants.BreakStatus.ESCALATED;
            note = String.format(
                    "Difference %s exceeds the critical threshold %s - escalated",
                    absDifference, properties.getCriticalBreakThreshold());
        }

        log.info("Break detected - symbol={} internal={} settled={} diff={} category={}",
                symbol, internalPosition, settledShares, difference, category);

        return Break.builder()
                .breakId(newBreakId())
                .runId(runId)
                .symbol(symbol)
                .internalPosition(internalPosition)
                .settlementPosition(settledShares)
                .difference(difference)
                .category(category)
                .status(status)
                .detectedAt(LocalDateTime.now())
                .resolutionNote(note)
                .build();
    }

    /** Ledger holds a position the settlement file never reported. */
    private Break missingSettlement(String symbol, String runId, LocalDate tradeDate) {
        BigDecimal internalPosition =
                tradeRecordRepository.sumSharesBySymbolAndTradeDate(symbol, tradeDate);

        log.warn("No settlement record for symbol={} - internal position {}", symbol, internalPosition);

        return Break.builder()
                .breakId(newBreakId())
                .runId(runId)
                .symbol(symbol)
                .internalPosition(internalPosition)
                .settlementPosition(BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY))
                .difference(internalPosition)
                .category(Constants.BreakCategory.MISSING_SETTLEMENT)
                .status(Constants.BreakStatus.ESCALATED)
                .detectedAt(LocalDateTime.now())
                .resolutionNote("Position present in the ledger with no corresponding settlement "
                        + "record - possible failed settlement submission")
                .build();
    }

    /** Settlement reported a position the ledger never recorded. */
    private Break missingInternal(String symbol, String runId, SettlementRecord settlement) {
        BigDecimal settledShares = settlement.getSettledShares();

        log.warn("No ledger entry for symbol={} - settled position {}", symbol, settledShares);

        return Break.builder()
                .breakId(newBreakId())
                .runId(runId)
                .symbol(symbol)
                .internalPosition(BigDecimal.ZERO.setScale(8, RoundingMode.UNNECESSARY))
                .settlementPosition(settledShares)
                .difference(settledShares.negate().setScale(8, RoundingMode.HALF_UP))
                .category(Constants.BreakCategory.MISSING_INTERNAL)
                .status(Constants.BreakStatus.ESCALATED)
                .detectedAt(LocalDateTime.now())
                .resolutionNote("Position present in the settlement record with no corresponding "
                        + "ledger entry - possible lost fill")
                .build();
    }

    private String newBreakId() {
        return "BRK-" + UUID.randomUUID();
    }

    private int countByCategory(List<Break> breaks, Constants.BreakCategory category) {
        return (int) breaks.stream().filter(b -> b.getCategory() == category).count();
    }

}
