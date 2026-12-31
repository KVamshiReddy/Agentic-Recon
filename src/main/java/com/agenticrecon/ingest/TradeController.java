package com.agenticrecon.ingest;

import com.agenticrecon.auth.SignedInUser;
import com.agenticrecon.common.TradingCalendar;
import com.agenticrecon.ledger.LedgerService;
import com.agenticrecon.ledger.LedgerService.CancelResult;
import com.agenticrecon.ledger.LedgerService.RecordResult;
import com.agenticrecon.ledger.TradeRecord;
import com.agenticrecon.ledger.TradeRecordRepository;
import com.agenticrecon.profile.ProfileService;
import com.agenticrecon.profile.ReconciliationProfile;
import com.agenticrecon.reconciliation.ReconciliationRunRepository;
import com.agenticrecon.reconciliation.RunStatus;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * Trade ingestion. Dates default to the current trade date (today, or the last
 * trading day on weekends and holidays) and must be trading days.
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
    private final ReconciliationRunRepository runRepository;

    /** Record one fill. 201 when written, 200 when it was already in the ledger. A person's is audited. */
    @PostMapping
    public ResponseEntity<TradeIngestResponse> record(@AuthenticationPrincipal SignedInUser user,
                                                      @Valid @RequestBody TradeRequest request) {
        RecordResult result;
        if (user.isApiKey()) {
            result = ledgerService.record(request.toEvent(user.companyId()));
        } else {
            result = ledgerService.recordByHand(request.toEvent(user.companyId()), user.actor());
        }
        HttpStatus status = result == RecordResult.RECORDED ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status)
                .body(new TradeIngestResponse(request.fillId(), request.tradeDate(), result));
    }

    /**
     * Cancel one fill. It stays listed, marked cancelled, and stops counting
     * towards the position. Cancelling it again changes nothing. To correct a
     * fill, cancel it and record the right one under a new fill id.
     */
    @PostMapping("/{fillId}/cancel")
    public TradeCancelResponse cancel(
            @AuthenticationPrincipal SignedInUser user,
            @PathVariable String fillId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate tradeDate,
            @Valid @RequestBody TradeCancelRequest request) {
        CancelResult result = ledgerService.cancel(user.companyId(), fillId, tradeDate, request.reason().strip(),
                user.actor());
        boolean reconciled = runRepository.existsByCompanyIdAndTradeDateAndStatus(
                user.companyId(), tradeDate, RunStatus.COMPLETED);
        return new TradeCancelResponse(fillId, tradeDate, result, reconciled);
    }

    /** Random fills; {@code sellPercent} of them (on average) are sells. */
    @PostMapping("/simulate")
    public SimulationResult simulate(
            @AuthenticationPrincipal SignedInUser user,
            @RequestParam(defaultValue = "20") @Min(1) @Max(10_000) int count,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate tradeDate,
            @RequestParam(defaultValue = "20") @Min(0) @Max(100) int sellPercent) {
        return tradeSimulator.simulate(user.companyId(), count, calendar.resolveTradeDate(tradeDate), sellPercent);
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
