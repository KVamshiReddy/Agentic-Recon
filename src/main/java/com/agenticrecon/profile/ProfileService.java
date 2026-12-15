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
 * Each company has exactly one profile, created with the company.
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

    /** The company's profile, which the engine works with. */
    @Transactional(readOnly = true)
    public ReconciliationProfile current(Long companyId) {
        ReconciliationProfile profile = profileRepository.findByCompanyId(companyId).orElse(null);
        if (profile == null) {
            throw new IllegalStateException("Company " + companyId + " has no reconciliation profile."
                    + " It should have been created with the company.");
        }
        return profile;
    }

    /**
     * The profile a new company starts with: a ledger at 8 decimal places
     * against a clearing house settling at 2, rounding HALF_UP.
     */
    @Transactional
    public ReconciliationProfile createDefault(Long companyId, String companyCode, String companyName, String actor) {
        ReconciliationProfile profile = profileRepository.save(ReconciliationProfile.builder()
                .companyId(companyId)
                .code(companyCode)
                .name(companyName)
                .ledgerScale(8)
                .settlementScale(2)
                .settlementRounding(RoundingMode.HALF_UP)
                .roundingThreshold(new BigDecimal("0.005"))
                .criticalThreshold(new BigDecimal("0.1"))
                .autoResolveEnabled(true)
                .updatedAt(calendar.now())
                .updatedBy(actor)
                .build());
        auditService.record(companyId, AuditService.ENTITY_PROFILE, profile.getCode(), "CREATED", actor,
                "default profile: ledgerScale 8, settlementScale 2, HALF_UP, thresholds 0.005 and 0.1");
        return profile;
    }

    @Transactional
    public ReconciliationProfile update(Long companyId, ProfileRequest request, String actor) {
        List<String> errors = validate(request);
        if (!errors.isEmpty()) {
            throw new BadRequestException("Invalid profile", errors);
        }

        ReconciliationProfile profile = current(companyId);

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
        auditService.record(companyId, AuditService.ENTITY_PROFILE, profile.getCode(), "UPDATED", actor, detail);
        log.info("Profile {} updated by {}: {}", profile.getCode(), actor, detail);
        return profile;
    }

    @Transactional(readOnly = true)
    public List<AuditLog> history(Long companyId) {
        ReconciliationProfile profile = current(companyId);
        return auditService.trail(companyId, AuditService.ENTITY_PROFILE, profile.getCode());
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
