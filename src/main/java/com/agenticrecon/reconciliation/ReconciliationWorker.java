package com.agenticrecon.reconciliation;

import com.agenticrecon.breaks.Break;
import com.agenticrecon.breaks.BreakCategory;
import com.agenticrecon.breaks.BreakClassifier;
import com.agenticrecon.breaks.BreakService;
import com.agenticrecon.common.TradingCalendar;
import com.agenticrecon.ledger.SymbolPosition;
import com.agenticrecon.ledger.TradeRecordRepository;
import com.agenticrecon.profile.ReconciliationProfile;
import com.agenticrecon.settlement.SettlementRecord;
import com.agenticrecon.settlement.SettlementRecordRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.UUID;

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
    private final ReconciliationRunRepository runRepository;
    private final BreakClassifier classifier;
    private final BreakService breakService;
    private final TradingCalendar calendar;

    @Transactional
    public ReconciliationOutcome reconcile(String runId, LocalDate tradeDate, ReconciliationProfile profile) {
        long start = System.nanoTime();
        LocalDateTime detectedAt = calendar.now();

        Map<String, BigDecimal> ledger = new HashMap<>();
        Long companyId = profile.getCompanyId();
        for (SymbolPosition position : tradeRecordRepository.sumPositionsByTradeDate(companyId, tradeDate)) {
            ledger.put(position.symbol(), position.shares());
        }
        Map<String, BigDecimal> settled = new HashMap<>();
        for (SettlementRecord record : settlementRecordRepository.findByCompanyIdAndTradeDateOrderBySymbol(companyId, tradeDate)) {
            settled.put(record.getSymbol(), record.getSettledShares());
        }

        // Every symbol on either side, in alphabetical order.
        SortedSet<String> symbols = new TreeSet<>();
        symbols.addAll(ledger.keySet());
        symbols.addAll(settled.keySet());

        List<Break> breaks = new ArrayList<>();
        for (String symbol : symbols) {
            BigDecimal internal = ledger.get(symbol);
            BigDecimal settlement = settled.get(symbol);
            Optional<BreakClassifier.Classification> result = classifier.classify(internal, settlement, profile);
            if (result.isEmpty()) {
                continue;
            }
            BreakClassifier.Classification c = result.get();
            Break b = Break.builder()
                    .companyId(companyId)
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
                    .build();
            breaks.add(b);
        }

        breakService.recordDetected(breaks, profile);
        int superseded = breakService.supersedeOpenBreaks(companyId, tradeDate, runId, breaks);
        // This run is still RUNNING, so the latest completed one is the run before it.
        Optional<ReconciliationRun> previous = runRepository.findFirstByCompanyIdAndTradeDateAndStatusOrderByIdDesc(
                companyId, tradeDate, RunStatus.COMPLETED);
        if (previous.isPresent()) {
            breakService.keepClosed(companyId, previous.get().getRunId(), breaks);
        }
        int autoResolved = 0;
        if (profile.isAutoResolveEnabled()) {
            autoResolved = breakService.autoResolve(runId, profile).autoResolved();
        }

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
        int count = 0;
        for (Break b : breaks) {
            if (b.getCategory() == category) {
                count++;
            }
        }
        return count;
    }

}
