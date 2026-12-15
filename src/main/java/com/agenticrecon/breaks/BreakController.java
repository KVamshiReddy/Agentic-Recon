package com.agenticrecon.breaks;

import com.agenticrecon.audit.AuditEntryResponse;
import com.agenticrecon.audit.AuditLog;
import com.agenticrecon.auth.SignedInUser;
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
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
            @AuthenticationPrincipal SignedInUser user,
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
        BreakFilter filter = new BreakFilter(user.companyId(), statuses, category, symbol, runId, tradeDate);
        ReconciliationProfile profile = profileService.current(user.companyId());
        return breakService.search(filter, pageable).map(b -> BreakResponse.from(b, profile));
    }

    @GetMapping("/{breakId}")
    public BreakResponse get(@AuthenticationPrincipal SignedInUser user, @PathVariable String breakId) {
        Break b = breakService.get(user.companyId(), breakId);
        return BreakResponse.from(b, profileService.current(user.companyId()));
    }

    @GetMapping("/{breakId}/audit")
    public List<AuditEntryResponse> audit(@AuthenticationPrincipal SignedInUser user,
                                          @PathVariable String breakId) {
        List<AuditEntryResponse> result = new ArrayList<>();
        for (AuditLog entry : breakService.auditTrail(user.companyId(), breakId)) {
            result.add(AuditEntryResponse.from(entry));
        }
        return result;
    }

    /** Adds a note to the audit trail without changing the status. Open to agents. */
    @PostMapping("/{breakId}/notes")
    public BreakResponse note(@AuthenticationPrincipal SignedInUser user, @PathVariable String breakId,
                              @Valid @RequestBody BreakActionRequest request) {
        Break b = breakService.addNote(user.companyId(), breakId, user.actor(), request.note().strip());
        return BreakResponse.from(b, profileService.current(user.companyId()));
    }

    /** Open to agents. */
    @PostMapping("/{breakId}/review")
    public BreakResponse review(@AuthenticationPrincipal SignedInUser user, @PathVariable String breakId,
                                @Valid @RequestBody BreakActionRequest request) {
        return act(user, breakId, BreakStatus.UNDER_REVIEW, request);
    }

    /** Open to agents. */
    @PostMapping("/{breakId}/escalate")
    public BreakResponse escalate(@AuthenticationPrincipal SignedInUser user, @PathVariable String breakId,
                                  @Valid @RequestBody BreakActionRequest request) {
        return act(user, breakId, BreakStatus.ESCALATED, request);
    }

    /** People only (OPERATOR or ADMIN): an agent never makes the final call on a break. */
    @PostMapping("/{breakId}/close")
    public BreakResponse close(@AuthenticationPrincipal SignedInUser user, @PathVariable String breakId,
                               @Valid @RequestBody BreakActionRequest request) {
        return act(user, breakId, BreakStatus.CLOSED, request);
    }

    private BreakResponse act(SignedInUser user, String breakId, BreakStatus target, BreakActionRequest request) {
        Break b = breakService.act(user.companyId(), breakId, target, user.actor(), request.note().strip());
        return BreakResponse.from(b, profileService.current(user.companyId()));
    }

}
