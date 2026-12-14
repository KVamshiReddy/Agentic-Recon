package com.agenticrecon.breaks;

import com.agenticrecon.audit.AuditEntryResponse;
import com.agenticrecon.audit.AuditLog;
import com.agenticrecon.profile.ProfileService;
import com.agenticrecon.profile.ReconciliationProfile;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/breaks")
@RequiredArgsConstructor
public class BreakController {

    private final BreakService breakService;
    private final ProfileService profileService;

    /**
     * Search breaks. Every filter is optional. {@code status} may be repeated
     * ({@code ?status=DETECTED&status=ESCALATED}); {@code open=true} means every
     * status that still needs action.
     */
    @GetMapping
    public Page<BreakResponse> search(
            @RequestParam(required = false) List<BreakStatus> status,
            @RequestParam(defaultValue = "false") boolean open,
            @RequestParam(required = false) BreakCategory category,
            @RequestParam(required = false) String symbol,
            @RequestParam(required = false) String runId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate tradeDate,
            @ParameterObject @PageableDefault(size = 50, sort = "id", direction = Sort.Direction.DESC) Pageable pageable) {

        Set<BreakStatus> statuses = EnumSet.noneOf(BreakStatus.class);
        if (status != null) {
            statuses.addAll(status);
        }
        if (open) {
            statuses.addAll(BreakStatus.OPEN);
        }
        BreakFilter filter = new BreakFilter(statuses, category, symbol, runId, tradeDate);
        ReconciliationProfile profile = profileService.current();
        return breakService.search(filter, pageable).map(b -> BreakResponse.from(b, profile));
    }

    @GetMapping("/{breakId}")
    public BreakResponse get(@PathVariable String breakId) {
        return BreakResponse.from(breakService.get(breakId), profileService.current());
    }

    @GetMapping("/{breakId}/audit")
    public List<AuditEntryResponse> audit(@PathVariable String breakId) {
        List<AuditEntryResponse> result = new ArrayList<>();
        for (AuditLog entry : breakService.auditTrail(breakId)) {
            result.add(AuditEntryResponse.from(entry));
        }
        return result;
    }

    @PostMapping("/{breakId}/review")
    public BreakResponse review(@PathVariable String breakId, @Valid @RequestBody BreakActionRequest request) {
        return act(breakId, BreakStatus.UNDER_REVIEW, request);
    }

    @PostMapping("/{breakId}/escalate")
    public BreakResponse escalate(@PathVariable String breakId, @Valid @RequestBody BreakActionRequest request) {
        return act(breakId, BreakStatus.ESCALATED, request);
    }

    @PostMapping("/{breakId}/close")
    public BreakResponse close(@PathVariable String breakId, @Valid @RequestBody BreakActionRequest request) {
        return act(breakId, BreakStatus.CLOSED, request);
    }

    private BreakResponse act(String breakId, BreakStatus target, BreakActionRequest request) {
        Break b = breakService.act(breakId, target, request.actor().strip(), request.note().strip());
        return BreakResponse.from(b, profileService.current());
    }

}
