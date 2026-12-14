package com.agenticrecon.reconciliation;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record RunResponse(
        String runId,
        LocalDate tradeDate,
        LocalDate settlementDate,
        RunStatus status,
        @Schema(nullable = true) Integer symbolsCompared,
        @Schema(nullable = true) Integer breaksDetected,
        @Schema(nullable = true) Integer roundingBreaks,
        @Schema(nullable = true) Integer toleranceBreaks,
        @Schema(nullable = true) Integer criticalBreaks,
        @Schema(nullable = true) Integer missingBreaks,
        @Schema(nullable = true) Integer autoResolved,
        @Schema(nullable = true) Integer superseded,
        LocalDateTime startedAt,
        @Schema(nullable = true) LocalDateTime completedAt,
        @Schema(nullable = true) Long durationMs,
        @Schema(nullable = true) String failureReason,
        @Schema(nullable = true) String profileCode,
        @Schema(nullable = true) Integer ledgerScale,
        @Schema(nullable = true) Integer settlementScale,
        @Schema(nullable = true) String roundingThreshold,
        @Schema(nullable = true) String criticalThreshold
) {

    public static RunResponse from(ReconciliationRun r) {
        return new RunResponse(
                r.getRunId(),
                r.getTradeDate(),
                r.getSettlementDate(),
                r.getStatus(),
                r.getSymbolsCompared(),
                r.getBreaksDetected(),
                r.getRoundingBreaks(),
                r.getToleranceBreaks(),
                r.getCriticalBreaks(),
                r.getMissingBreaks(),
                r.getAutoResolved(),
                r.getSuperseded(),
                r.getStartedAt(),
                r.getCompletedAt(),
                r.getDurationMs(),
                r.getFailureReason(),
                r.getProfileCode(),
                r.getLedgerScale(),
                r.getSettlementScale(),
                plain(r.getRoundingThreshold()),
                plain(r.getCriticalThreshold()));
    }

    private static String plain(BigDecimal value) {
        if (value == null) {
            return null;
        }
        return value.stripTrailingZeros().toPlainString();
    }

}
