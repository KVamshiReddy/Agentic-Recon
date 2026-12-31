package com.agenticrecon.breaks;

import java.util.EnumSet;
import java.util.Set;

/**
 * Break lifecycle, as a state machine.
 *
 * <pre>
 *   DETECTED ──► AUTO_RESOLVED          (engine, ROUNDING only)
 *      │
 *      ├──► UNDER_REVIEW ◄──► ESCALATED
 *      │          │               │
 *      └──────────┴───────────────┴──► CLOSED          (operator)
 *
 *   any open status ──► SUPERSEDED     (a newer run for the same trade date)
 * </pre>
 *
 * AUTO_RESOLVED, CLOSED and SUPERSEDED are terminal. A finished break is never
 * reopened: if the discrepancy is still there, the next run detects it again as
 * a new break, so each break's history stays a true record of one detection.
 * If nothing changed since a person closed it, that new break is closed too.
 */
public enum BreakStatus {

    DETECTED,
    UNDER_REVIEW,
    ESCALATED,
    AUTO_RESOLVED,
    CLOSED,
    SUPERSEDED;

    /** Statuses an operator still has to act on. */
    public static final Set<BreakStatus> OPEN = EnumSet.of(DETECTED, UNDER_REVIEW, ESCALATED);

    public boolean isOpen() {
        return OPEN.contains(this);
    }

    public boolean canTransitionTo(BreakStatus target) {
        return switch (this) {
            case DETECTED -> target == UNDER_REVIEW || target == ESCALATED
                    || target == AUTO_RESOLVED || target == CLOSED || target == SUPERSEDED;
            case UNDER_REVIEW -> target == ESCALATED || target == CLOSED || target == SUPERSEDED;
            case ESCALATED -> target == UNDER_REVIEW || target == CLOSED || target == SUPERSEDED;
            case AUTO_RESOLVED, CLOSED, SUPERSEDED -> false;
        };
    }

}
