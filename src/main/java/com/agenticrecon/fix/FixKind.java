package com.agenticrecon.fix;

public enum FixKind {

    /** The same fill was recorded twice: cancel the later copy. */
    CANCEL_DUPLICATE,

    /** The fill was booked on the wrong trade date: cancel it there and record it on the right one. */
    MOVE_TRADE_DATE

}
