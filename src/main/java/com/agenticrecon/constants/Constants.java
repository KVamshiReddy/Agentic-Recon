package com.agenticrecon.constants;

public class Constants {

    public enum BreakCategory {

        /** |diff| within the rounding tolerance — an artifact of 8dp vs 2dp. */
        ROUNDING,

        /** Beyond rounding tolerance but under the critical threshold. */
        TOLERANCE_EXCEEDED,

        /** Beyond the critical threshold — a genuine discrepancy. */
        CRITICAL,

        /** Ledger holds a position the settlement file never reported. */
        MISSING_SETTLEMENT,

        /** Settlement reported a position the ledger never recorded. */
        MISSING_INTERNAL,

        /** Same fill ingested more than once. */
        DUPLICATE

    }

    public enum BreakStatus {

        DETECTED,
        UNDER_REVIEW,
        AUTO_RESOLVED,
        ESCALATED,
        CLOSED

    }

}
