package com.agenticrecon.breaks;

import com.agenticrecon.common.Decimals;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** A break as the API exposes it. Positions are plain decimal strings; null means that side is absent. */
public record BreakResponse(
        String breakId,
        String runId,
        LocalDate tradeDate,
        String symbol,
        String internalPosition,
        String settlementPosition,
        String difference,
        BreakCategory category,
        BreakStatus status,
        LocalDateTime detectedAt,
        LocalDateTime resolvedAt,
        String resolutionNote
) {

    public static BreakResponse from(Break b) {
        return new BreakResponse(
                b.getBreakId(),
                b.getRunId(),
                b.getTradeDate(),
                b.getSymbol(),
                Decimals.plain(b.getInternalPosition()),
                Decimals.plain(b.getSettlementPosition()),
                Decimals.plain(b.getDifference()),
                b.getCategory(),
                b.getStatus(),
                b.getDetectedAt(),
                b.getResolvedAt(),
                b.getResolutionNote());
    }

}
