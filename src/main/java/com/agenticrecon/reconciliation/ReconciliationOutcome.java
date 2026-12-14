package com.agenticrecon.reconciliation;

/** What one reconciliation pass found and did. Produced by {@link ReconciliationWorker}. */
public record ReconciliationOutcome(
        int symbolsCompared,
        int breaksDetected,
        int roundingBreaks,
        int toleranceBreaks,
        int criticalBreaks,
        int missingBreaks,
        int autoResolved,
        int superseded,
        long durationMs
) {
}
