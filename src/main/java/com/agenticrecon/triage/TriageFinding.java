package com.agenticrecon.triage;

/**
 * What the triage agent concluded about one break. Checked by
 * {@link AiBreakTriager#check} before anything is recorded.
 *
 * @param cause       the kind of cause, for counting and scoring
 * @param likelyCause what most probably caused the break, in a sentence or two
 * @param evidence    the figures it based that on
 * @param nextStep    what a person should do next
 * @param escalate    true when someone more senior should decide
 * @param confidence  how sure it is
 */
public record TriageFinding(
        Cause cause,
        String likelyCause,
        String evidence,
        String nextStep,
        boolean escalate,
        Confidence confidence
) {

    public enum Cause {
        /** The clearing house rounded each fill separately. Nothing is wrong. */
        SETTLEMENT_ROUNDING,
        /** The same fill is in our ledger twice. */
        DUPLICATE_FILL,
        /** A fill is booked on the wrong trade date. */
        WRONG_TRADE_DATE,
        /** The clearing house settled a fill our ledger doesn't have. */
        MISSING_FILL,
        /** We hold a position the clearing house settled nothing for. */
        NOT_SETTLED,
        /** The figures don't say. */
        UNKNOWN
    }

    public enum Confidence { LOW, MEDIUM, HIGH }

}
