package com.agenticrecon.ingest;

import com.agenticrecon.auth.SignedInUser;
import com.agenticrecon.common.TradingCalendar;
import com.agenticrecon.ledger.LedgerService;
import com.agenticrecon.ledger.LedgerService.RecordResult;
import com.agenticrecon.ledger.TradeRecord;
import com.agenticrecon.ledger.TradeRecordRepository;
import com.agenticrecon.profile.ProfileService;
import com.agenticrecon.profile.ReconciliationProfile;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * Trade ingestion. Dates default to the current trade date (today, or the last
 * business day on weekends and holidays) and must be business days.
 */
@RestController
@RequestMapping("/api/trades")
@RequiredArgsConstructor
public class TradeController {

    private final LedgerService ledgerService;
    private final TradeSimulator tradeSimulator;
    private final TradeRecordRepository tradeRecordRepository;
    private final TradingCalendar calendar;
    private final ProfileService profileService;

    /** Record one fill. 201 when written, 200 when it was already in the ledger. */
    @PostMapping
    public ResponseEntity<TradeIngestResponse> record(@AuthenticationPrincipal SignedInUser user,
                                                      @Valid @RequestBody TradeRequest request) {
        RecordResult result = ledgerService.record(request.toEvent(user.companyId()));
        HttpStatus status = result == RecordResult.RECORDED ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status)
                .body(new TradeIngestResponse(request.fillId(), request.tradeDate(), result));
    }

    @PostMapping("/simulate")
    public SimulationResult simulate(
            @AuthenticationPrincipal SignedInUser user,
            @RequestParam(defaultValue = "20") @Min(1) @Max(10_000) int count,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate tradeDate) {
        return tradeSimulator.simulate(user.companyId(), count, calendar.resolveTradeDate(tradeDate));
    }

    @GetMapping
    public Page<TradeResponse> list(
            @AuthenticationPrincipal SignedInUser user,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate tradeDate,
            @RequestParam(required = false) String symbol,
            @ParameterObject @PageableDefault(size = 50, sort = "id", direction = Sort.Direction.DESC) Pageable pageable) {

        LocalDate date = calendar.resolveTradeDate(tradeDate);
        Page<TradeRecord> page;
        if (symbol == null) {
            page = tradeRecordRepository.findByCompanyIdAndTradeDate(user.companyId(), date, pageable);
        } else {
            page = tradeRecordRepository.findByCompanyIdAndTradeDateAndSymbol(user.companyId(), date, symbol, pageable);
        }
        ReconciliationProfile profile = profileService.current(user.companyId());
        return page.map(record -> TradeResponse.from(record, profile));
    }

}
