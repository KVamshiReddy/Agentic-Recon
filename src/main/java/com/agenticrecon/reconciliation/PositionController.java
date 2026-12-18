package com.agenticrecon.reconciliation;

import com.agenticrecon.auth.SignedInUser;
import com.agenticrecon.breaks.BreakCategory;
import com.agenticrecon.breaks.BreakClassifier;
import com.agenticrecon.common.Decimals;
import com.agenticrecon.common.TradingCalendar;
import com.agenticrecon.ledger.SymbolPosition;
import com.agenticrecon.ledger.TradeRecordRepository;
import com.agenticrecon.profile.ProfileService;
import com.agenticrecon.profile.ReconciliationProfile;
import com.agenticrecon.settlement.SettlementRecord;
import com.agenticrecon.settlement.SettlementRecordRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;

/**
 * Ledger versus settlement for a trade date, without creating a run. Shows the
 * precision gap (for example 8dp against 2dp) directly, before any break is recorded.
 */
@RestController
@RequestMapping("/api/positions")
@RequiredArgsConstructor
public class PositionController {

    private final TradeRecordRepository tradeRecordRepository;
    private final SettlementRecordRepository settlementRecordRepository;
    private final TradingCalendar calendar;
    private final BreakClassifier classifier;
    private final ProfileService profileService;

    @GetMapping
    @Transactional(readOnly = true)
    public List<PositionView> positions(
            @AuthenticationPrincipal SignedInUser user,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate tradeDate) {

        LocalDate date = calendar.resolveTradeDate(tradeDate);
        Long companyId = user.companyId();
        ReconciliationProfile profile = profileService.current(companyId);

        Map<String, BigDecimal> ledger = new HashMap<>();
        for (SymbolPosition position : tradeRecordRepository.sumPositionsByTradeDate(companyId, date)) {
            ledger.put(position.symbol(), position.shares());
        }
        Map<String, BigDecimal> settled = new HashMap<>();
        for (SettlementRecord record : settlementRecordRepository.findByCompanyIdAndTradeDateOrderBySymbol(companyId, date)) {
            settled.put(record.getSymbol(), record.getSettledShares());
        }

        // Every symbol on either side, in alphabetical order.
        TreeSet<String> symbols = new TreeSet<>();
        symbols.addAll(ledger.keySet());
        symbols.addAll(settled.keySet());

        List<PositionView> result = new ArrayList<>();
        for (String symbol : symbols) {
            BigDecimal internal = ledger.get(symbol);
            BigDecimal settlement = settled.get(symbol);
            BigDecimal difference = classifier.difference(internal, settlement, profile);
            BreakCategory category = null;
            Optional<BreakClassifier.Classification> classification = classifier.classify(internal, settlement, profile);
            if (classification.isPresent()) {
                category = classification.get().category();
            }
            // Matched also covers buys and sells netting to zero with nothing settled.
            boolean matched = classification.isEmpty();

            result.add(new PositionView(
                    symbol,
                    Decimals.format(internal, profile.getLedgerScale()),
                    Decimals.format(settlement, profile.getSettlementScale()),
                    difference.toPlainString(),
                    matched,
                    category));
        }
        return result;
    }

}
