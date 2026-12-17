package com.agenticrecon.triage;

/**
 * What the triage agent concluded about one break. Checked by
 * {@link AiBreakTriager#check} before anything is recorded.
 *
 * @param likelyCause what most probably caused the break, in a sentence or two
 * @param evidence    the figures it based that on
 * @param nextStep    what a person should do next
 * @param escalate    true when someone more senior should decide
 * @param confidence  how sure it is
 */
public record TriageFinding(
        String likelyCause,
        String evidence,
        String nextStep,
        boolean escalate,
        Confidence confidence
) {

    public enum Confidence { LOW, MEDIUM, HIGH }

}
