package com.agenticrecon.profile;

import com.agenticrecon.audit.AuditEntryResponse;
import com.agenticrecon.audit.AuditLog;
import com.agenticrecon.auth.SignedInUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;

/** The reconciliation profile: precision of each side, rounding and thresholds. */
@RestController
@RequestMapping("/api/profile")
@RequiredArgsConstructor
public class ProfileController {

    private final ProfileService profileService;

    @GetMapping
    public ProfileResponse get(@AuthenticationPrincipal SignedInUser user) {
        return ProfileResponse.from(profileService.current(user.companyId()));
    }

    /** Replaces every setting. Applies to trades, settlements and runs from now on. ADMIN only. */
    @PutMapping
    public ProfileResponse update(@AuthenticationPrincipal SignedInUser user,
                                  @Valid @RequestBody ProfileRequest request) {
        return ProfileResponse.from(profileService.update(user.companyId(), request, user.actor()));
    }

    /** Every change made to the profile, oldest first. */
    @GetMapping("/history")
    public List<AuditEntryResponse> history(@AuthenticationPrincipal SignedInUser user) {
        List<AuditEntryResponse> result = new ArrayList<>();
        for (AuditLog entry : profileService.history(user.companyId())) {
            result.add(AuditEntryResponse.from(entry));
        }
        return result;
    }

}
