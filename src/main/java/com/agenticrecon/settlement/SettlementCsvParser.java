package com.agenticrecon.settlement;

import com.agenticrecon.common.Decimals;
import com.agenticrecon.common.error.BadRequestException;
import com.agenticrecon.ingest.TradeRequest;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Parses a settlement file: one position per symbol for a single trade date.
 *
 * <pre>
 * symbol,settled_shares
 * AAPL,12.34
 * MSFT,0.50
 * </pre>
 *
 * The header is required. Quantities must be non-negative with no more decimal
 * places than the profile's settlementScale, the precision the counterparty
 * settles at. Each symbol may
 * appear only once. Every problem in the file is reported, with line numbers,
 * rather than stopping at the first, so a bad file can be fixed in one pass.
 * Quoted fields are not supported.
 */
public final class SettlementCsvParser {

    public record Row(String symbol, BigDecimal settledShares) {
    }

    static final String HEADER = "symbol,settled_shares";
    static final int MAX_ROWS = 10_000;
    private static final int MAX_REPORTED_ERRORS = 50;
    private static final Pattern SYMBOL = Pattern.compile(TradeRequest.SYMBOL_PATTERN);

    private SettlementCsvParser() {
    }

    public static List<Row> parse(InputStream input, int settlementScale) {
        List<Row> rows = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        boolean headerSeen = false;
        int lineNumber = 0;

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                if (lineNumber == 1 && line.startsWith("﻿")) {
                    line = line.substring(1);
                }
                line = line.strip();
                if (line.isEmpty()) {
                    continue;
                }

                if (!headerSeen) {
                    if (!line.replace(" ", "").equalsIgnoreCase(HEADER)) {
                        throw new BadRequestException("Settlement file must start with the header '" + HEADER + "'");
                    }
                    headerSeen = true;
                    continue;
                }

                if (rows.size() >= MAX_ROWS) {
                    throw new BadRequestException("Settlement file has more than " + MAX_ROWS + " rows");
                }

                parseRow(line, lineNumber, settlementScale, rows, errors, seen);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read settlement file", e);
        }

        if (!headerSeen) {
            throw new BadRequestException("Settlement file is empty");
        }
        if (!errors.isEmpty()) {
            List<String> reported = errors.size() > MAX_REPORTED_ERRORS
                    ? errors.subList(0, MAX_REPORTED_ERRORS) : errors;
            throw new BadRequestException(
                    "Settlement file has " + errors.size() + " invalid line(s)", reported);
        }
        if (rows.isEmpty()) {
            throw new BadRequestException("Settlement file has a header but no positions");
        }
        return rows;
    }

    private static void parseRow(String line, int lineNumber, int settlementScale, List<Row> rows,
                                 List<String> errors, Set<String> seen) {
        String[] fields = line.split(",", -1);
        if (fields.length != 2) {
            errors.add("line " + lineNumber + ": expected 2 columns, found " + fields.length);
            return;
        }

        String symbol = fields[0].strip();
        String quantity = fields[1].strip();

        if (!SYMBOL.matcher(symbol).matches()) {
            errors.add("line " + lineNumber + ": invalid symbol '" + symbol + "'");
            return;
        }
        if (!seen.add(symbol)) {
            errors.add("line " + lineNumber + ": duplicate symbol " + symbol);
            return;
        }

        BigDecimal shares;
        try {
            shares = new BigDecimal(quantity);
        } catch (NumberFormatException e) {
            errors.add("line " + lineNumber + ": '" + quantity + "' is not a number");
            return;
        }
        if (shares.signum() < 0) {
            errors.add("line " + lineNumber + ": settled shares cannot be negative");
            return;
        }
        if (Decimals.decimalPlaces(shares) > settlementScale) {
            errors.add("line " + lineNumber + ": " + quantity + " has more than " + settlementScale + " decimal places");
            return;
        }
        if (shares.precision() - shares.scale() > 20) {
            errors.add("line " + lineNumber + ": " + quantity + " is too large");
            return;
        }

        rows.add(new Row(symbol, Decimals.withMinScale(shares, settlementScale)));
    }

}
