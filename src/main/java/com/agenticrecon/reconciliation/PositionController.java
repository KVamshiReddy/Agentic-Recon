package com.agenticrecon.reconciliation;

import com.agenticrecon.breaks.BreakCategory;
import com.agenticrecon.breaks.BreakClassifier;
import com.agenticrecon.common.Decimals;
import com.agenticrecon.common.TradingCalendar;
import com.agenticrecon.ledger.SymbolPosition;
import com.agenticrecon.ledger.TradeRecordRepository;
import com.agenticrecon.settlement.SettlementRecord;
import com.agenticrecon.settlement.SettlementRecordRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Ledger versus settlement for a trade date, without creating a run. Shows the
 * 8dp-versus-2dp gap directly, before any break is recorded.
 */
@RestController
@RequestMapping("/api/positions")
@RequiredArgsConstructor
public class PositionController {

    private final TradeRecordRepository tradeRecordRepository;
    private final SettlementRecordRepository settlementRecordRepository;
    private final TradingCalendar calendar;
    private final BreakClassifier classifier;

    @GetMapping
    @Transactional(readOnly = true)
    public List<PositionView> positions(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate tradeDate) {

        LocalDate date = calendar.resolveTradeDate(tradeDate);
        Map<String, BigDecimal> ledger = tradeRecordRepository.sumPositionsByTradeDate(date).stream()
                .collect(Collectors.toMap(SymbolPosition::symbol, SymbolPosition::shares));
        Map<String, BigDecimal> settled = settlementRecordRepository.findByTradeDateOrderBySymbol(date).stream()
                .collect(Collectors.toMap(SettlementRecord::getSymbol, SettlementRecord::getSettledShares));

        TreeSet<String> symbols = new TreeSet<>(ledger.keySet());
        symbols.addAll(settled.keySet());

        return symbols.stream().map(symbol -> {
            BigDecimal internal = ledger.get(symbol);
            BigDecimal settlement = settled.get(symbol);
            BigDecimal difference = Decimals.toLedgerScale(internal == null ? BigDecimal.ZERO : internal)
                    .subtract(Decimals.toLedgerScale(settlement == null ? BigDecimal.ZERO : settlement));
            boolean matched = internal != null && settlement != null && difference.signum() == 0;
            BreakCategory category = classifier.classify(internal, settlement)
                    .map(BreakClassifier.Classification::category)
                    .orElse(null);
            return new PositionView(symbol, Decimals.plain(internal), Decimals.plain(settlement),
                    difference.toPlainString(), matched, category);
        }).toList();
    }

}
