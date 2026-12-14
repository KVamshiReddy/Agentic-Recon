package com.agenticrecon.reconciliation;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record RunResponse(
        String runId,
        LocalDate tradeDate,
        LocalDate settlementDate,
        RunStatus status,
        Integer symbolsCompared,
        Integer breaksDetected,
        Integer roundingBreaks,
        Integer toleranceBreaks,
        Integer criticalBreaks,
        Integer missingBreaks,
        Integer autoResolved,
        Integer superseded,
        LocalDateTime startedAt,
        LocalDateTime completedAt,
        Long durationMs,
        String failureReason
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
                r.getFailureReason());
    }

}
