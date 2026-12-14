package com.agenticrecon.common;

import java.math.BigDecimal;

/**
 * Decimal helpers shared by the ledger, settlement and break code.
 *
 * The number of decimal places is not fixed here: it comes from the
 * reconciliation profile (ledgerScale, settlementScale).
 *
 * API responses carry quantities as plain strings ("0.00456789"), never JSON
 * numbers: most JSON clients parse numbers into binary floating point, which
 * would reintroduce exactly the precision errors this engine exists to catch.
 */
public final class Decimals {

    private Decimals() {
    }

    /**
     * The number of decimal places a value really uses, ignoring trailing zeros.
     * 1.50 uses 1, 2.000 uses 0, 0.00000001 uses 8.
     */
    public static int decimalPlaces(BigDecimal value) {
        int places = value.stripTrailingZeros().scale();
        if (places < 0) {
            return 0;
        }
        return places;
    }

    /**
     * Shows a value with at least {@code minScale} decimal places, padding with
     * zeros. Never removes a digit: a value with more decimal places than
     * {@code minScale} is shown in full. Null stays null.
     *
     * Values come back from the database at NUMERIC(38, 18), so this is what
     * turns 1.500000000000000000 into 1.50000000 for an 8dp ledger.
     */
    public static String format(BigDecimal value, int minScale) {
        if (value == null) {
            return null;
        }
        return withMinScale(value, minScale).toPlainString();
    }

    /** The value with trailing zeros removed, then padded back to at least {@code minScale} places. */
    public static BigDecimal withMinScale(BigDecimal value, int minScale) {
        BigDecimal result = value.stripTrailingZeros();
        if (result.scale() < minScale) {
            result = result.setScale(minScale);
        }
        return result;
    }

}
