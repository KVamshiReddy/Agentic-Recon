package com.agenticrecon.fix;

/**
 * What happened after a fix was approved.
 *
 * @param reconciled false when the fix was made but a rerun didn't finish: run the date again by hand
 * @param cleared    true when the rerun no longer finds an open break for the symbol
 */
public record FixResult(ProposedFix fix, String symbol, boolean reconciled, boolean cleared) {
}
