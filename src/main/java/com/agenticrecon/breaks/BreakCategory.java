package com.agenticrecon.breaks;

import java.util.EnumSet;
import java.util.Set;

public enum BreakCategory {

    /** |diff| within the rounding tolerance: an artifact of the ledger being more precise than settlement. */
    ROUNDING,

    /** Beyond the rounding tolerance but not past the critical threshold. */
    TOLERANCE_EXCEEDED,

    /** Beyond the critical threshold: a genuine discrepancy. */
    CRITICAL,

    /** The ledger holds a position the settlement file never reported. */
    MISSING_SETTLEMENT,

    /** Settlement reported a position the ledger never recorded. */
    MISSING_INTERNAL;

    /** Reported as soon as a run finds them. */
    public static final Set<BreakCategory> SERIOUS = EnumSet.of(CRITICAL, MISSING_SETTLEMENT, MISSING_INTERNAL);

}
