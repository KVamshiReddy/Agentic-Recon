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

    /**
     * Shows what a settlement file would load, without saving anything. Finds
     * which column is which (a mapping saved for this header, recognised
     * column names, or an AI suggestion), or uses the columns given. Check the
     * result, then load the file with {@code /upload}.
     */
    @PostMapping(path = "/upload/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public SettlementPreviewResponse preview(
            @AuthenticationPrincipal SignedInUser user,
            @RequestPart("file") MultipartFile file,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate tradeDate,
            @RequestParam(required = false) String symbolColumn,
            @RequestParam(required = false) String quantityColumn,
            @RequestParam(required = false) String tradeDateColumn) {
        return settlementService.preview(user.companyId(), calendar.resolveTradeDate(tradeDate), file,
                ColumnMapping.fromParameters(symbolColumn, quantityColumn, tradeDateColumn));
    }

    /**
     * Load a settlement file for a trade date. Without column parameters the
     * file needs a header the app recognises ({@code symbol,settled_shares},
     * {@code Ticker,Qty Settled}, ...) or one a mapping was saved for. With
     * them, the columns are used as given and remembered for the next file
     * with this header. {@code fileHash} from the preview makes sure the file
     * loaded is the one that was checked.
     */
    @PostMapping(path = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public SettlementResult upload(
            @AuthenticationPrincipal SignedInUser user,
            @RequestPart("file") MultipartFile file,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate tradeDate,
            @RequestParam(defaultValue = "false") boolean replace,
            @RequestParam(required = false) String symbolColumn,
            @RequestParam(required = false) String quantityColumn,
            @RequestParam(required = false) String tradeDateColumn,
            @RequestParam(required = false) MappingSource mappingSource,
            @RequestParam(required = false) String fileHash) {
        return settlementService.upload(user.companyId(), calendar.resolveTradeDate(tradeDate), replace, file,
                ColumnMapping.fromParameters(symbolColumn, quantityColumn, tradeDateColumn), mappingSource,
                fileHash, user.actor());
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
