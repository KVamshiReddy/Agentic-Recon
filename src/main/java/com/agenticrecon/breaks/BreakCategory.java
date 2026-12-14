package com.agenticrecon.breaks;

public enum BreakCategory {

    /** |diff| within the rounding tolerance: an artifact of 8dp vs 2dp. */
    ROUNDING,

    /** Beyond the rounding tolerance but not past the critical threshold. */
    TOLERANCE_EXCEEDED,

    /** Beyond the critical threshold: a genuine discrepancy. */
    CRITICAL,

    /** The ledger holds a position the settlement file never reported. */
    MISSING_SETTLEMENT,

    /** Settlement reported a position the ledger never recorded. */
    MISSING_INTERNAL

}
