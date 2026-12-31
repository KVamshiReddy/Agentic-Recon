package com.agenticrecon.monitoring;

import java.util.List;

/**
 * Something a person should look at, found by {@link OperationsMonitor}.
 *
 * @param kind        what happened
 * @param companyCode the company it concerns
 * @param summary     one line, readable on its own
 * @param details     one line per run or break, may be empty
 * @param page        the app's page to open for this, such as /runs/RUN-1, or null
 */
public record OperationsAlert(Kind kind, String companyCode, String summary, List<String> details, String page) {

    public enum Kind {
        /** A reconciliation run ended FAILED: that date's breaks are unknown. */
        RUN_FAILED,
        /** A run found breaks beyond the critical threshold, or with one side missing. */
        SERIOUS_BREAKS,
        /** Breaks still open long after their trade date. */
        BREAKS_AGEING
    }

}
