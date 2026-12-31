package com.agenticrecon.fix;

import com.agenticrecon.auth.SignedInUser;
import com.agenticrecon.common.error.ForbiddenException;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Fixes for a break: anyone may read what is proposed, only a person (OPERATOR
 * or ADMIN) may approve one. An API key never can: it changes the ledger.
 */
@RestController
@RequestMapping("/api/breaks/{breakId}/fixes")
@RequiredArgsConstructor
public class FixController {

    private final FixService fixService;

    /** Changes to the ledger that would clear this break. Often none. */
    @GetMapping
    public List<ProposedFix> proposed(@AuthenticationPrincipal SignedInUser user, @PathVariable String breakId) {
        return fixService.proposed(user.companyId(), breakId);
    }

    /** Makes one of the proposed fixes and reconciles again. 409 when it is no longer proposed. */
    @PostMapping("/approve")
    public FixResult approve(@AuthenticationPrincipal SignedInUser user, @PathVariable String breakId,
                             @Valid @RequestBody FixRequest request) {
        if (user.isApiKey()) {
            throw new ForbiddenException("Fixes are approved by people only, not by API keys");
        }
        return fixService.apply(user.companyId(), breakId, request, user.actor());
    }

}
