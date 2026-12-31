package com.agenticrecon.triage;

import com.agenticrecon.auth.SignedInUser;
import com.agenticrecon.common.TradingCalendar;
import com.agenticrecon.common.error.ForbiddenException;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * AI triage of breaks. Started here by people only (OPERATOR or ADMIN), never by an
 * API key: each call sends data to the AI provider and costs money, so a person
 * decides when that happens. The AI writes a note and may escalate; it never
 * closes a break.
 */
@RestController
@RequestMapping("/api/breaks")
@RequiredArgsConstructor
public class TriageController {

    private final BreakTriageService triageService;
    private final TradingCalendar calendar;

    /** Triages one open break. 503 when AI is off or unreachable; nothing is recorded then. */
    @PostMapping("/{breakId}/triage")
    public TriageResponse triage(@AuthenticationPrincipal SignedInUser user, @PathVariable String breakId) {
        requirePerson(user);
        return triageService.triage(user.companyId(), breakId, user.actor());
    }

    /** Triages a trade date's open TOLERANCE_EXCEEDED, CRITICAL and missing breaks not triaged yet. */
    @PostMapping("/triage")
    public TriageDateResponse triageDate(
            @AuthenticationPrincipal SignedInUser user,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate tradeDate) {
        requirePerson(user);
        return triageService.triageDate(user.companyId(), calendar.resolveTradeDate(tradeDate), user.actor());
    }

    private static void requirePerson(SignedInUser user) {
        if (user.isApiKey()) {
            throw new ForbiddenException("AI triage is started by people only, not by API keys");
        }
    }

}
