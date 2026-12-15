package com.agenticrecon.settlement;

import com.agenticrecon.auth.SignedInUser;
import com.agenticrecon.common.TradingCalendar;
import com.agenticrecon.profile.ProfileService;
import com.agenticrecon.profile.ReconciliationProfile;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/api/settlements")
@RequiredArgsConstructor
public class SettlementController {

    private final SettlementService settlementService;
    private final TradingCalendar calendar;
    private final ProfileService profileService;

    /**
     * Simulate the clearing house for a trade date. The fault parameters inject
     * deliberate discrepancies so every break category can be demonstrated.
     */
    @PostMapping("/generate")
    public SettlementResult generate(
            @AuthenticationPrincipal SignedInUser user,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate tradeDate,
            @RequestParam(defaultValue = "false") boolean replace,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100) int missing,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100) int phantom,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100) int tolerance,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100) int critical) {

        return settlementService.generate(user.companyId(), calendar.resolveTradeDate(tradeDate), replace,
                new FaultPlan(missing, phantom, tolerance, critical), user.actor());
    }

    /** Load a settlement file (CSV: {@code symbol,settled_shares}) for a trade date. */
    @PostMapping(path = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public SettlementResult upload(
            @AuthenticationPrincipal SignedInUser user,
            @RequestPart("file") MultipartFile file,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate tradeDate,
            @RequestParam(defaultValue = "false") boolean replace) {
        return settlementService.upload(user.companyId(), calendar.resolveTradeDate(tradeDate), replace, file,
                user.actor());
    }

    @GetMapping
    public List<SettlementRecordResponse> list(
            @AuthenticationPrincipal SignedInUser user,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate tradeDate) {
        ReconciliationProfile profile = profileService.current(user.companyId());
        LocalDate date = calendar.resolveTradeDate(tradeDate);
        List<SettlementRecordResponse> result = new ArrayList<>();
        for (SettlementRecord record : settlementService.forTradeDate(user.companyId(), date)) {
            result.add(SettlementRecordResponse.from(record, profile));
        }
        return result;
    }

}
