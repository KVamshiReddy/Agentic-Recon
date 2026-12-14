package com.agenticrecon.settlement;

/**
 * Deliberate discrepancies to inject into a simulated settlement file, so every
 * break category can be demonstrated and tested on demand.
 *
 * Faults are applied to ledger symbols in alphabetical order: the first
 * {@code missing} symbols are left out, the next {@code tolerance} are shifted
 * by 0.05 shares, and the next {@code critical} by 1.00 share. {@code phantom}
 * symbols that were never traded are added.
 *
 * @param missing   symbols left out of settlement, giving MISSING_SETTLEMENT breaks
 * @param phantom   untraded symbols added to settlement, giving MISSING_INTERNAL breaks
 * @param tolerance symbols off by 0.05 shares, giving TOLERANCE_EXCEEDED breaks
 * @param critical  symbols off by 1.00 share, giving CRITICAL breaks
 */
public record FaultPlan(int missing, int phantom, int tolerance, int critical) {

    public static final FaultPlan NONE = new FaultPlan(0, 0, 0, 0);

    /** Faults that consume a ledger symbol each. */
    public int ledgerSymbolsNeeded() {
        return missing + tolerance + critical;
    }

}
