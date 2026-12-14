package com.agenticrecon.profile;

import java.math.RoundingMode;
import java.time.LocalDateTime;

/** The profile as the API exposes it. Thresholds are plain decimal strings. */
public record ProfileResponse(
        String code,
        String name,
        int ledgerScale,
        int settlementScale,
        RoundingMode settlementRounding,
        String roundingThreshold,
        String criticalThreshold,
        boolean autoResolveEnabled,
        LocalDateTime updatedAt,
        String updatedBy
) {

    public static ProfileResponse from(ReconciliationProfile p) {
        return new ProfileResponse(
                p.getCode(),
                p.getName(),
                p.getLedgerScale(),
                p.getSettlementScale(),
                p.getSettlementRounding(),
                p.getRoundingThreshold().stripTrailingZeros().toPlainString(),
                p.getCriticalThreshold().stripTrailingZeros().toPlainString(),
                p.isAutoResolveEnabled(),
                p.getUpdatedAt(),
                p.getUpdatedBy());
    }

}
