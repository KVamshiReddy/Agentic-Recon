package com.agenticrecon.reconciliation;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDate;

/** The API-facing summary of a full detect-then-resolve cycle. */
@Data
@Builder
public class ReconciliationRunResult {

    private String runId;
    private LocalDate tradeDate;
    private String status;
    private int symbolsCompared;
    private int totalBreaks;
    private int roundingBreaks;
    private int toleranceExceededBreaks;
    private int criticalBreaks;
    private int missingBreaks;
    private int autoResolved;
    private int escalated;
    private long durationMs;

}
