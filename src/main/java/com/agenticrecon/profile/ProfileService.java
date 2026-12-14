package com.agenticrecon.profile;

import com.agenticrecon.audit.AuditLog;
import com.agenticrecon.audit.AuditService;
import com.agenticrecon.common.TradingCalendar;
import com.agenticrecon.common.error.BadRequestException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads and changes the reconciliation profile. Every change is audited with
 * the old and new value of each setting.
 *
 * A change applies to work done after it. Data already recorded is kept exactly
 * as it was written, and each run keeps a copy of the settings it used.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ProfileService {

    private final ReconciliationProfileRepository profileRepository;
    private final AuditService auditService;
    private final TradingCalendar calendar;

    /** The profile the engine works with. */
    @Transactional(readOnly = true)
    public ReconciliationProfile current() {
        ReconciliationProfile profile = profileRepository.findByCode(ReconciliationProfile.DEFAULT_CODE).orElse(null);
        if (profile == null) {
            throw new IllegalStateException("No reconciliation profile '" + ReconciliationProfile.DEFAULT_CODE
                    + "'. The database migration should have created it.");
        }
        return profile;
    }

    @Transactional
    public ReconciliationProfile update(ProfileRequest request) {
        List<String> errors = validate(request);
        if (!errors.isEmpty()) {
            throw new BadRequestException("Invalid profile", errors);
        }

        ReconciliationProfile profile = current();

        List<String> changes = new ArrayList<>();
        addChange(changes, "name", profile.getName(), request.name().strip());
        addChange(changes, "ledgerScale", profile.getLedgerScale(), request.ledgerScale());
        addChange(changes, "settlementScale", profile.getSettlementScale(), request.settlementScale());
        addChange(changes, "settlementRounding", profile.getSettlementRounding(), request.settlementRounding());
        addChange(changes, "roundingThreshold", plain(profile.getRoundingThreshold()), plain(request.roundingThreshold()));
        addChange(changes, "criticalThreshold", plain(profile.getCriticalThreshold()), plain(request.criticalThreshold()));
        addChange(changes, "autoResolveEnabled", profile.isAutoResolveEnabled(), request.autoResolveEnabled());

        if (changes.isEmpty()) {
            return profile;
        }

        String actor = request.actor().strip();
        profile.setName(request.name().strip());
        profile.setLedgerScale(request.ledgerScale());
        profile.setSettlementScale(request.settlementScale());
        profile.setSettlementRounding(request.settlementRounding());
        profile.setRoundingThreshold(request.roundingThreshold());
        profile.setCriticalThreshold(request.criticalThreshold());
        profile.setAutoResolveEnabled(request.autoResolveEnabled());
        profile.setUpdatedAt(calendar.now());
        profile.setUpdatedBy(actor);

        String detail = String.join("; ", changes);
        auditService.record(AuditService.ENTITY_PROFILE, profile.getCode(), "UPDATED", actor, detail);
        log.info("Profile {} updated by {}: {}", profile.getCode(), actor, detail);
        return profile;
    }

    @Transactional(readOnly = true)
    public List<AuditLog> history() {
        return auditService.trail(AuditService.ENTITY_PROFILE, ReconciliationProfile.DEFAULT_CODE);
    }

    /** Every problem with the request, so all of them can be fixed in one go. */
    private List<String> validate(ProfileRequest request) {
        List<String> errors = new ArrayList<>();

        if (request.ledgerScale() < 0 || request.ledgerScale() > ReconciliationProfile.MAX_SCALE) {
            errors.add("ledgerScale must be between 0 and " + ReconciliationProfile.MAX_SCALE);
        }
        if (request.settlementScale() < 0 || request.settlementScale() > ReconciliationProfile.MAX_SCALE) {
            errors.add("settlementScale must be between 0 and " + ReconciliationProfile.MAX_SCALE);
        }
        if (request.settlementRounding() == RoundingMode.UNNECESSARY) {
            errors.add("settlementRounding cannot be UNNECESSARY: it must say how the counterparty rounds");
        }

        BigDecimal rounding = request.roundingThreshold();
        BigDecimal critical = request.criticalThreshold();
        if (rounding.signum() <= 0) {
            errors.add("roundingThreshold must be greater than 0");
        }
        if (critical.signum() <= 0) {
            errors.add("criticalThreshold must be greater than 0");
        }
        if (rounding.compareTo(critical) >= 0) {
            errors.add("roundingThreshold must be lower than criticalThreshold");
        }
        if (decimalPlaces(rounding) > ReconciliationProfile.MAX_SCALE
                || decimalPlaces(critical) > ReconciliationProfile.MAX_SCALE) {
            errors.add("thresholds can have at most " + ReconciliationProfile.MAX_SCALE + " decimal places");
        }
        return errors;
    }

    private static int decimalPlaces(BigDecimal value) {
        return value.stripTrailingZeros().scale();
    }

    private static void addChange(List<String> changes, String field, Object before, Object after) {
        if (!before.equals(after)) {
            changes.add(field + " " + before + " -> " + after);
        }
    }

    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

}
