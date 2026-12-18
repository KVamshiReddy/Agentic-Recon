package com.agenticrecon.monitoring;

import java.util.List;

/**
 * Something a person should look at, found by {@link OperationsMonitor}.
 *
 * @param kind        what happened
 * @param companyCode the company it concerns
 * @param summary     one line, readable on its own
 * @param details     one line per run or break, may be empty
 */
public record OperationsAlert(Kind kind, String companyCode, String summary, List<String> details) {

    public enum Kind {
        /** A reconciliation run ended FAILED: that date's breaks are unknown. */
        RUN_FAILED,
        /** Breaks still open long after their trade date. */
        BREAKS_AGEING
    }

}
