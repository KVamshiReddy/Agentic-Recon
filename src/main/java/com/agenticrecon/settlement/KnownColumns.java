package com.agenticrecon.settlement;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Recognises settlement file columns by name, without AI: "Ticker" is the
 * symbol, "Qty Settled" the settled shares, "Trade Dt" the trade date.
 *
 * Names are compared after {@link #normalize}: lower case, letters and digits
 * only, so "Settled_Shares", "settled shares" and "SETTLED-SHARES" all match.
 *
 * Only names that clearly mean the settled quantity are accepted. A plain
 * "Quantity" or "Shares" could just as well be the quantity traded, and
 * reading the wrong column would turn every symbol into a break, so those
 * are left for a person (or the AI, with a person confirming) to decide.
 */
public final class KnownColumns {

    static final Set<String> SYMBOL_NAMES = Set.of(
            "symbol", "ticker", "tickersymbol", "sym", "stocksymbol", "securitysymbol", "securityticker");

    static final Set<String> QUANTITY_NAMES = Set.of(
            "settledshares", "settledqty", "settledquantity", "qtysettled", "quantitysettled",
            "sharessettled", "settlementqty", "settlementquantity", "settlementshares",
            "settledposition", "settledunits", "unitssettled");

    static final Set<String> TRADE_DATE_NAMES = Set.of(
            "tradedate", "tradedt", "trddate", "trddt", "tradeday");

    /**
     * The result of looking at a header.
     *
     * @param mapping the columns found, or null if the symbol or settled shares column is missing or ambiguous
     * @param problem why there is no mapping, or null
     */
    public record Detection(ColumnMapping mapping, String problem) {
    }

    private KnownColumns() {
    }

    public static Detection detect(List<String> header) {
        List<String> symbols = matching(header, SYMBOL_NAMES);
        List<String> quantities = matching(header, QUANTITY_NAMES);
        List<String> tradeDates = matching(header, TRADE_DATE_NAMES);

        List<String> problems = new ArrayList<>();
        checkOne(symbols, "symbol", problems);
        checkOne(quantities, "settled shares", problems);
        if (tradeDates.size() > 1) {
            problems.add("Columns " + quoted(tradeDates) + " all look like the trade date.");
        }
        if (!problems.isEmpty()) {
            return new Detection(null, String.join(" ", problems)
                    + " The header is " + quoted(header) + "."
                    + " Use the header symbol,settled_shares, or preview the file to choose the columns.");
        }

        String tradeDate = null;
        if (tradeDates.size() == 1) {
            tradeDate = tradeDates.get(0);
        }
        return new Detection(new ColumnMapping(symbols.get(0), quantities.get(0), tradeDate), null);
    }

    /** Lower case, letters and digits only. */
    public static String normalize(String columnName) {
        StringBuilder result = new StringBuilder();
        String lower = columnName.toLowerCase(Locale.ROOT);
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
                result.append(c);
            }
        }
        return result.toString();
    }

    /**
     * Identifies a header layout: SHA-256 of the normalized column names in
     * order. Two files from the same clearing house share it, so a mapping
     * confirmed for one applies to the next.
     */
    public static String signature(List<String> header) {
        List<String> normalized = new ArrayList<>();
        for (String name : header) {
            normalized.add(normalize(name));
        }
        return sha256(String.join(",", normalized).getBytes(StandardCharsets.UTF_8));
    }

    static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    private static List<String> matching(List<String> header, Set<String> names) {
        List<String> found = new ArrayList<>();
        for (String column : header) {
            if (names.contains(normalize(column))) {
                found.add(column);
            }
        }
        return found;
    }

    private static void checkOne(List<String> found, String meaning, List<String> problems) {
        if (found.isEmpty()) {
            problems.add("No column is recognised as the " + meaning + ".");
        } else if (found.size() > 1) {
            problems.add("Columns " + quoted(found) + " all look like the " + meaning + ".");
        }
    }

    private static String quoted(List<String> names) {
        List<String> parts = new ArrayList<>();
        for (String name : names) {
            parts.add("'" + name + "'");
        }
        return String.join(", ", parts);
    }

}
