package com.agenticrecon.reconciliation;

import com.agenticrecon.breaks.Break;
import com.agenticrecon.breaks.BreakCategory;
import com.agenticrecon.breaks.BreakClassifier;
import com.agenticrecon.breaks.BreakService;
import com.agenticrecon.common.TradingCalendar;
import com.agenticrecon.config.ReconciliationProperties;
import com.agenticrecon.ledger.SymbolPosition;
import com.agenticrecon.ledger.TradeRecordRepository;
import com.agenticrecon.settlement.SettlementRecord;
import com.agenticrecon.settlement.SettlementRecordRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The reconciliation pass itself, as one transaction: read both sides,
 * classify every symbol, supersede stale breaks, save the new ones and
 * auto-resolve rounding artifacts.
 *
 * All or nothing. If anything fails, no breaks from this run are saved, nothing
 * is superseded, and the exception propagates so the run is recorded as FAILED.
 * A symbol that cannot be checked must never look like a symbol that matched.
 */
@Service
@RequiredArgsConstructor
public class ReconciliationWorker {

    private final TradeRecordRepository tradeRecordRepository;
    private final SettlementRecordRepository settlementRecordRepository;
    private final BreakClassifier classifier;
    private final BreakService breakService;
    private final ReconciliationProperties properties;
    private final TradingCalendar calendar;

    @Transactional
    public ReconciliationOutcome reconcile(String runId, LocalDate tradeDate) {
        long start = System.nanoTime();
        LocalDateTime detectedAt = calendar.now();

        Map<String, BigDecimal> ledger = tradeRecordRepository.sumPositionsByTradeDate(tradeDate).stream()
                .collect(Collectors.toMap(SymbolPosition::symbol, SymbolPosition::shares));
        Map<String, BigDecimal> settled = settlementRecordRepository.findByTradeDateOrderBySymbol(tradeDate).stream()
                .collect(Collectors.toMap(SettlementRecord::getSymbol, SettlementRecord::getSettledShares));

        SortedSet<String> symbols = new TreeSet<>(ledger.keySet());
        symbols.addAll(settled.keySet());

        List<Break> breaks = new ArrayList<>();
        for (String symbol : symbols) {
            BigDecimal internal = ledger.get(symbol);
            BigDecimal settlement = settled.get(symbol);
            classifier.classify(internal, settlement).ifPresent(c -> breaks.add(Break.builder()
                    .breakId("BRK-" + UUID.randomUUID())
                    .runId(runId)
                    .tradeDate(tradeDate)
                    .symbol(symbol)
                    .internalPosition(internal)
                    .settlementPosition(settlement)
                    .difference(c.difference())
                    .category(c.category())
                    .status(c.status())
                    .detectedAt(detectedAt)
                    .resolutionNote(c.note())
                    .build()));
        }

        int superseded = breakService.supersedeOpenBreaks(tradeDate, runId);
        breakService.recordDetected(breaks);
        int autoResolved = properties.autoResolveEnabled()
                ? breakService.autoResolve(runId).autoResolved()
                : 0;

        return new ReconciliationOutcome(
                symbols.size(),
                breaks.size(),
                count(breaks, BreakCategory.ROUNDING),
                count(breaks, BreakCategory.TOLERANCE_EXCEEDED),
                count(breaks, BreakCategory.CRITICAL),
                count(breaks, BreakCategory.MISSING_SETTLEMENT) + count(breaks, BreakCategory.MISSING_INTERNAL),
                autoResolved,
                superseded,
                (System.nanoTime() - start) / 1_000_000);
    }

    private static int count(List<Break> breaks, BreakCategory category) {
        return (int) breaks.stream().filter(b -> b.getCategory() == category).count();
    }

}
