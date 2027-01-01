package com.agenticrecon.overview;

import com.agenticrecon.auth.SignedInUser;
import com.agenticrecon.breaks.BreakCategory;
import com.agenticrecon.breaks.BreakRepository;
import com.agenticrecon.breaks.BreakStatus;
import com.agenticrecon.breaks.CategoryCount;
import com.agenticrecon.common.TradingCalendar;
import com.agenticrecon.config.ReconciliationProperties;
import com.agenticrecon.ledger.TradeRecordRepository;
import com.agenticrecon.profile.ProfileService;
import com.agenticrecon.profile.ReconciliationProfile;
import com.agenticrecon.reconciliation.ReconciliationRun;
import com.agenticrecon.reconciliation.ReconciliationRunRepository;
import com.agenticrecon.reconciliation.RunResponse;
import com.agenticrecon.reconciliation.RunStatus;
import com.agenticrecon.settlement.SettlementRecord;
import com.agenticrecon.settlement.SettlementRecordRepository;
import com.agenticrecon.settlement.SettlementSource;
import com.agenticrecon.triage.BreakTriageService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Read-only summaries for the dashboard. */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class OverviewController {

    /** The UI gets the holidays from this many years back to this many years ahead. */
    private static final int CALENDAR_YEARS = 5;

    private final TradeRecordRepository tradeRecordRepository;
    private final SettlementRecordRepository settlementRecordRepository;
    private final ReconciliationRunRepository runRepository;
    private final BreakRepository breakRepository;
    private final TradingCalendar calendar;
    private final ReconciliationProperties properties;
    private final ProfileService profileService;
    private final BreakTriageService breakTriageService;

    @Value("${springdoc.swagger-ui.enabled:true}")
    private boolean apiDocsEnabled;

    @GetMapping("/overview")
    @Transactional(readOnly = true)
    public OverviewResponse overview(
            @AuthenticationPrincipal SignedInUser user,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate tradeDate) {
        Long companyId = user.companyId();
        LocalDate date = calendar.resolveTradeDate(tradeDate);
        List<SettlementRecord> settlement =
                settlementRecordRepository.findByCompanyIdAndTradeDateOrderBySymbol(companyId, date);

        RunResponse latestRun = null;
        Optional<ReconciliationRun> latest = runRepository.findFirstByCompanyIdAndTradeDateOrderByIdDesc(companyId, date);
        if (latest.isPresent()) {
            latestRun = RunResponse.from(latest.get());
        }

        // Every category, with 0 for those that have no open breaks.
        Map<BreakCategory, Long> counts = new HashMap<>();
        for (CategoryCount count : breakRepository.countByCategory(companyId, date, BreakStatus.OPEN)) {
            counts.put(count.category(), count.count());
        }
        List<CategoryCount> byCategory = new ArrayList<>();
        long openForDate = 0;
        for (BreakCategory category : BreakCategory.values()) {
            long count = counts.getOrDefault(category, 0L);
            byCategory.add(new CategoryCount(category, count));
            openForDate += count;
        }

        SettlementSource settlementSource = null;
        if (!settlement.isEmpty()) {
            settlementSource = settlement.get(0).getSource();
        }

        return new OverviewResponse(
                date,
                calendar.settlementDateFor(date),
                new OverviewResponse.Trades(
                        tradeRecordRepository.countByCompanyIdAndTradeDate(companyId, date),
                        tradeRecordRepository.sumPositionsByTradeDate(companyId, date).size()),
                new OverviewResponse.Settlement(
                        !settlement.isEmpty(),
                        settlement.size(),
                        settlementSource),
                latestRun,
                latest.isPresent() && changedSince(latest.get()),
                openForDate,
                byCategory,
                breakRepository.countByCompanyIdAndStatusIn(companyId, BreakStatus.OPEN));
    }

    /** A failed run is reported as such, and one in progress has not finished reading, so only a completed run counts. */
    private boolean changedSince(ReconciliationRun run) {
        if (run.getStatus() != RunStatus.COMPLETED) {
            return false;
        }
        Long companyId = run.getCompanyId();
        LocalDate date = run.getTradeDate();
        LocalDateTime started = run.getStartedAt();
        return tradeRecordRepository.existsByCompanyIdAndTradeDateAndCreatedAtAfter(companyId, date, started)
                || tradeRecordRepository.existsByCompanyIdAndTradeDateAndCancelledAtAfter(companyId, date, started)
                || settlementRecordRepository.existsByCompanyIdAndTradeDateAndCreatedAtAfter(companyId, date, started);
    }

    @GetMapping("/settings")
    public SettingsResponse settings(@AuthenticationPrincipal SignedInUser user) {
        ReconciliationProfile profile = profileService.current(user.companyId());
        LocalDate today = calendar.currentTradeDate();
        LocalDate from = LocalDate.of(today.getYear() - CALENDAR_YEARS, 1, 1);
        LocalDate to = LocalDate.of(today.getYear() + CALENDAR_YEARS, 12, 31);
        String aiProblem = breakTriageService.problem(user.companyId());
        return new SettingsResponse(
                today,
                properties.zone().getId(),
                calendar.marketHolidays(from, to),
                calendar.settlementHolidays(from, to),
                profile.getRoundingThreshold().stripTrailingZeros().toPlainString(),
                profile.getCriticalThreshold().stripTrailingZeros().toPlainString(),
                profile.isAutoResolveEnabled(),
                profile.getLedgerScale(),
                profile.getSettlementScale(),
                profile.getSettlementRounding(),
                aiProblem == null,
                aiProblem,
                apiDocsEnabled);
    }

}
