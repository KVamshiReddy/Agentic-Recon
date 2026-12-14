package com.agenticrecon.overview;

import com.agenticrecon.breaks.BreakCategory;
import com.agenticrecon.breaks.BreakRepository;
import com.agenticrecon.breaks.BreakStatus;
import com.agenticrecon.breaks.CategoryCount;
import com.agenticrecon.common.TradingCalendar;
import com.agenticrecon.config.ReconciliationProperties;
import com.agenticrecon.ledger.TradeRecordRepository;
import com.agenticrecon.profile.ProfileService;
import com.agenticrecon.profile.ReconciliationProfile;
import com.agenticrecon.reconciliation.ReconciliationRunRepository;
import com.agenticrecon.reconciliation.RunResponse;
import com.agenticrecon.settlement.SettlementRecord;
import com.agenticrecon.settlement.SettlementRecordRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Read-only summaries for the dashboard. */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class OverviewController {

    private final TradeRecordRepository tradeRecordRepository;
    private final SettlementRecordRepository settlementRecordRepository;
    private final ReconciliationRunRepository runRepository;
    private final BreakRepository breakRepository;
    private final TradingCalendar calendar;
    private final ReconciliationProperties properties;
    private final ProfileService profileService;

    @GetMapping("/overview")
    @Transactional(readOnly = true)
    public OverviewResponse overview(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate tradeDate) {

        LocalDate date = calendar.resolveTradeDate(tradeDate);

        List<SettlementRecord> settlement = settlementRecordRepository.findByTradeDateOrderBySymbol(date);
        RunResponse latestRun = runRepository.findFirstByTradeDateOrderByIdDesc(date)
                .map(RunResponse::from)
                .orElse(null);

        Map<BreakCategory, Long> counts = breakRepository.countByCategory(date, BreakStatus.OPEN).stream()
                .collect(Collectors.toMap(CategoryCount::category, CategoryCount::count));
        List<CategoryCount> byCategory = Arrays.stream(BreakCategory.values())
                .map(c -> new CategoryCount(c, counts.getOrDefault(c, 0L)))
                .toList();

        return new OverviewResponse(
                date,
                calendar.settlementDateFor(date),
                new OverviewResponse.Trades(
                        tradeRecordRepository.countByTradeDate(date),
                        tradeRecordRepository.sumPositionsByTradeDate(date).size()),
                new OverviewResponse.Settlement(
                        !settlement.isEmpty(),
                        settlement.size(),
                        settlement.isEmpty() ? null : settlement.get(0).getSource()),
                latestRun,
                byCategory.stream().mapToLong(CategoryCount::count).sum(),
                byCategory,
                breakRepository.countByStatusIn(BreakStatus.OPEN));
    }

    @GetMapping("/settings")
    public SettingsResponse settings() {
        ReconciliationProfile profile = profileService.current();
        List<LocalDate> holidays = new ArrayList<>(properties.holidays());
        Collections.sort(holidays);
        return new SettingsResponse(
                calendar.currentTradeDate(),
                properties.zone().getId(),
                holidays,
                profile.getRoundingThreshold().stripTrailingZeros().toPlainString(),
                profile.getCriticalThreshold().stripTrailingZeros().toPlainString(),
                profile.isAutoResolveEnabled(),
                profile.getLedgerScale(),
                profile.getSettlementScale(),
                profile.getSettlementRounding());
    }

}
