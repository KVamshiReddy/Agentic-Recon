package com.agenticrecon.triage;

import com.agenticrecon.breaks.Break;
import com.agenticrecon.profile.ReconciliationProfile;

/**
 * Looks into one break and says what probably caused it. It only reads: what
 * gets recorded, and whether the break is escalated, is decided by
 * {@link BreakTriageService}. See {@code AiConfig} for which implementation is used.
 */
public interface BreakTriager {

    /** False when no AI is configured, so callers can say so instead of trying. */
    boolean enabled();

    /**
     * @throws TriageFailedException when the AI can't be reached or its answer can't be used
     */
    TriageFinding investigate(Break b, ReconciliationProfile profile);

}
