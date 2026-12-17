package com.agenticrecon.triage;

import java.time.LocalDate;
import java.util.List;

/**
 * The result of triaging a trade date's open breaks.
 *
 * @param triaged               breaks triaged now
 * @param failed                breaks the AI could not triage, with the reason; nothing was recorded on them
 * @param skippedAlreadyTriaged open breaks the AI triage had already looked at
 * @param skippedRounding       open ROUNDING breaks, which don't need it
 * @param leftForLater          breaks not reached: over the per-request limit, or after a failure
 */
public record TriageDateResponse(
        LocalDate tradeDate,
        List<TriageResponse> triaged,
        List<Failure> failed,
        int skippedAlreadyTriaged,
        int skippedRounding,
        int leftForLater
) {

    public record Failure(String breakId, String symbol, String reason) {
    }

}
