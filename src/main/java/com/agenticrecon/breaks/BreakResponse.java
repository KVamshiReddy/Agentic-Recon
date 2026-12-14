package com.agenticrecon.breaks;

import com.agenticrecon.common.Decimals;
import com.agenticrecon.profile.ReconciliationProfile;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** A break as the API exposes it. Positions are plain decimal strings; null means that side is absent. */
public record BreakResponse(
        String breakId,
        String runId,
        LocalDate tradeDate,
        String symbol,
        @Schema(nullable = true) String internalPosition,
        @Schema(nullable = true) String settlementPosition,
        String difference,
        BreakCategory category,
        BreakStatus status,
        LocalDateTime detectedAt,
        @Schema(nullable = true) LocalDateTime resolvedAt,
        String resolutionNote
) {

    public static BreakResponse from(Break b, ReconciliationProfile profile) {
        return new BreakResponse(
                b.getBreakId(),
                b.getRunId(),
                b.getTradeDate(),
                b.getSymbol(),
                Decimals.format(b.getInternalPosition(), profile.getLedgerScale()),
                Decimals.format(b.getSettlementPosition(), profile.getSettlementScale()),
                Decimals.format(b.getDifference(), profile.compareScale()),
                b.getCategory(),
                b.getStatus(),
                b.getDetectedAt(),
                b.getResolvedAt(),
                b.getResolutionNote());
    }

}
