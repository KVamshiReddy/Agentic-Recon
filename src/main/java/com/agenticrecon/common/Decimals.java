package com.agenticrecon.common;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Decimal helpers shared by the ledger, settlement and break code.
 *
 * API responses carry quantities as plain strings ("0.00456789"), never JSON
 * numbers: most JSON clients parse numbers into binary floating point, which
 * would reintroduce exactly the precision errors this engine exists to catch.
 */
public final class Decimals {

    /** Ledger precision: fractional shares at 8 decimal places. */
    public static final int LEDGER_SCALE = 8;

    /** Settlement precision: the clearing house settles at 2 decimal places. */
    public static final int SETTLEMENT_SCALE = 2;

    private Decimals() {
    }

    public static String plain(BigDecimal value) {
        return value == null ? null : value.toPlainString();
    }

    /** Widens or confirms a value at ledger scale. Never rounds away precision. */
    public static BigDecimal toLedgerScale(BigDecimal value) {
        return value.setScale(LEDGER_SCALE, RoundingMode.UNNECESSARY);
    }

}
