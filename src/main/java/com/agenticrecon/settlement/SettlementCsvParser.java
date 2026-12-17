package com.agenticrecon.settlement;

import com.agenticrecon.common.Decimals;
import com.agenticrecon.common.error.BadRequestException;
import com.agenticrecon.ingest.TradeRequest;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Reads settlement positions out of a CSV file: one position per symbol for a
 * single trade date.
 *
 * <pre>
 * symbol,settled_shares
 * AAPL,12.34
 * MSFT,0.50
 * </pre>
 *
 * The columns may be in any order, and the file may have other columns, which
 * are ignored. A {@link ColumnMapping} says which column is which: recognised
 * from the header by {@link KnownColumns}, remembered from an earlier file, or
 * chosen by a person (possibly on an AI's suggestion). However the mapping was
 * found, the values are always checked here, the same way.
 *
 * Quantities must be non-negative with no more decimal places than the
 * profile's settlementScale, the precision the counterparty settles at. Each
 * symbol may appear only once. If the file has a trade date column, every row
 * must be for the trade date the file is loaded for. Every problem in the file
 * is reported, with line numbers, rather than stopping at the first, so a bad
 * file can be fixed in one pass.
 */
public final class SettlementCsvParser {

    public record Row(String symbol, BigDecimal settledShares) {
    }

    /**
     * What the file holds under a mapping.
     *
     * @param rows   the valid positions, in file order
     * @param lines  the line number of each row in {@code rows}
     * @param errors one message per invalid line, all of them
     */
    public record Validation(List<Row> rows, List<Integer> lines, List<String> errors) {
    }

    static final int MAX_REPORTED_ERRORS = 50;
    static final Pattern SYMBOL = Pattern.compile(TradeRequest.SYMBOL_PATTERN);

    /** Trade date formats accepted in a trade date column. */
    private static final List<DateTimeFormatter> DATE_FORMATS = List.of(
            DateTimeFormatter.ISO_LOCAL_DATE,           // 2026-12-10
            DateTimeFormatter.BASIC_ISO_DATE,           // 20261210
            DateTimeFormatter.ofPattern("M/d/uuuu"));   // 12/10/2026, US order

    private SettlementCsvParser() {
    }

    /**
     * Parses a file whose columns are recognised by name (see {@link KnownColumns}).
     * A trade date column, if there is one, is not checked: there is no trade
     * date to check it against.
     */
    public static List<Row> parse(InputStream input, int settlementScale) {
        CsvTable table;
        try {
            table = CsvReader.read(input.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read settlement file", e);
        }
        KnownColumns.Detection detection = KnownColumns.detect(table.header());
        if (detection.mapping() == null) {
            throw new BadRequestException(detection.problem());
        }
        Validation validation = validate(table, detection.mapping(), settlementScale, null);
        throwIfInvalid(validation);
        return validation.rows();
    }

    /**
     * Reads every row under the mapping. Never throws for bad rows: they are
     * reported in {@link Validation#errors()}, so a preview can show them.
     *
     * @param mapping   must have no {@link ColumnMapping#problems problems} for this table
     * @param tradeDate the trade date the file is loaded for; null skips the trade date check
     */
    public static Validation validate(CsvTable table, ColumnMapping mapping, int settlementScale, LocalDate tradeDate) {
        int symbolIndex = table.indexOf(mapping.symbolColumn());
        int quantityIndex = table.indexOf(mapping.quantityColumn());
        int tradeDateIndex = -1;
        if (mapping.tradeDateColumn() != null && tradeDate != null) {
            tradeDateIndex = table.indexOf(mapping.tradeDateColumn());
        }

        List<Row> rows = new ArrayList<>();
        List<Integer> lines = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int columns = table.header().size();

        for (CsvTable.CsvRow csvRow : table.rows()) {
            String prefix = "line " + csvRow.lineNumber() + ": ";
            if (csvRow.problem() != null) {
                errors.add(prefix + csvRow.problem());
                continue;
            }
            List<String> fields = csvRow.fields();
            if (fields.size() != columns) {
                errors.add(prefix + "expected " + columns + " columns, found " + fields.size());
                continue;
            }

            String error = null;
            if (tradeDateIndex >= 0) {
                error = checkTradeDate(fields.get(tradeDateIndex), tradeDate);
            }
            Row row = null;
            if (error == null) {
                String symbol = fields.get(symbolIndex);
                String quantity = fields.get(quantityIndex);
                error = checkSymbol(symbol, seen);
                if (error == null) {
                    error = checkQuantity(quantity, settlementScale);
                }
                if (error == null) {
                    row = new Row(symbol, Decimals.withMinScale(new BigDecimal(quantity), settlementScale));
                }
            }

            if (error != null) {
                errors.add(prefix + error);
            } else {
                rows.add(row);
                lines.add(csvRow.lineNumber());
            }
        }
        return new Validation(rows, lines, errors);
    }

    /** Throws a 400 listing the invalid lines (at most 50), or if there is nothing to load. */
    public static void throwIfInvalid(Validation validation) {
        List<String> errors = validation.errors();
        if (!errors.isEmpty()) {
            List<String> reported = errors;
            if (errors.size() > MAX_REPORTED_ERRORS) {
                reported = errors.subList(0, MAX_REPORTED_ERRORS);
            }
            throw new BadRequestException("Settlement file has " + errors.size() + " invalid line(s)", reported);
        }
        if (validation.rows().isEmpty()) {
            throw new BadRequestException("Settlement file has a header but no positions");
        }
    }

    /** The date in one of the accepted formats, or null if it is in none of them. */
    public static LocalDate parseDate(String value) {
        String text = value.strip();
        for (DateTimeFormatter format : DATE_FORMATS) {
            try {
                return LocalDate.parse(text, format);
            } catch (DateTimeParseException notThisFormat) {
                // try the next one
            }
        }
        return null;
    }

    private static String checkTradeDate(String value, LocalDate tradeDate) {
        LocalDate date = parseDate(value);
        if (date == null) {
            return "'" + value + "' is not a date (use 2026-12-10, 20261210 or 12/10/2026)";
        }
        if (!date.equals(tradeDate)) {
            return "trade date " + date + " is not " + tradeDate + ", the trade date being loaded";
        }
        return null;
    }

    private static String checkSymbol(String symbol, Set<String> seen) {
        if (!SYMBOL.matcher(symbol).matches()) {
            return "invalid symbol '" + symbol + "'";
        }
        if (!seen.add(symbol)) {
            return "duplicate symbol " + symbol;
        }
        return null;
    }

    private static String checkQuantity(String quantity, int settlementScale) {
        BigDecimal shares;
        try {
            shares = new BigDecimal(quantity);
        } catch (NumberFormatException e) {
            return "'" + quantity + "' is not a number";
        }
        if (shares.signum() < 0) {
            return "settled shares cannot be negative";
        }
        if (Decimals.decimalPlaces(shares) > settlementScale) {
            return quantity + " has more than " + settlementScale + " decimal places";
        }
        if (shares.precision() - shares.scale() > 20) {
            return quantity + " is too large";
        }
        return null;
    }

}
