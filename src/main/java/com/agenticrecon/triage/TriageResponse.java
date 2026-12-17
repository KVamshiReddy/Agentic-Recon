package com.agenticrecon.triage;

import com.agenticrecon.breaks.BreakStatus;
import com.agenticrecon.triage.TriageFinding.Confidence;

/**
 * What the AI triage found for one break, and what was recorded.
 *
 * @param escalationRecommended the AI thinks someone more senior should decide
 * @param escalated             this triage moved the break to ESCALATED (false if it already was)
 * @param status                the break's status afterwards
 */
public record TriageResponse(
        String breakId,
        String symbol,
        String likelyCause,
        String evidence,
        String nextStep,
        Confidence confidence,
        boolean escalationRecommended,
        boolean escalated,
        BreakStatus status
) {
}
