package com.agenticrecon.settlement;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.ArrayList;
import java.util.List;

/**
 * Which columns of a settlement file hold what, by column name as it appears
 * in the header.
 *
 * @param symbolColumn    the stock symbol
 * @param quantityColumn  the number of shares settled
 * @param tradeDateColumn the trade date, if the file has one; every row must
 *                        then be for the trade date the file is loaded for
 */
public record ColumnMapping(
        String symbolColumn,
        String quantityColumn,
        @Schema(nullable = true) String tradeDateColumn
) {

    public ColumnMapping {
        symbolColumn = blankToNull(symbolColumn);
        quantityColumn = blankToNull(quantityColumn);
        tradeDateColumn = blankToNull(tradeDateColumn);
    }

    /** Builds a mapping from request parameters, or returns null if none were given. */
    public static ColumnMapping fromParameters(String symbolColumn, String quantityColumn, String tradeDateColumn) {
        ColumnMapping mapping = new ColumnMapping(symbolColumn, quantityColumn, tradeDateColumn);
        if (mapping.symbolColumn() == null && mapping.quantityColumn() == null && mapping.tradeDateColumn() == null) {
            return null;
        }
        return mapping;
    }

    /** Everything wrong with this mapping for this file; empty when it can be used. */
    public List<String> problems(CsvTable table) {
        List<String> problems = new ArrayList<>();
        if (symbolColumn == null) {
            problems.add("Choose the column that holds the symbol");
        } else if (table.indexOf(symbolColumn) < 0) {
            problems.add("The file has no column '" + symbolColumn + "'");
        }
        if (quantityColumn == null) {
            problems.add("Choose the column that holds the settled shares");
        } else if (table.indexOf(quantityColumn) < 0) {
            problems.add("The file has no column '" + quantityColumn + "'");
        }
        if (tradeDateColumn != null && table.indexOf(tradeDateColumn) < 0) {
            problems.add("The file has no column '" + tradeDateColumn + "'");
        }

        if (symbolColumn != null && symbolColumn.equalsIgnoreCase(String.valueOf(quantityColumn))) {
            problems.add("'" + symbolColumn + "' cannot be both the symbol and the settled shares");
        }
        if (tradeDateColumn != null) {
            if (tradeDateColumn.equalsIgnoreCase(String.valueOf(symbolColumn))
                    || tradeDateColumn.equalsIgnoreCase(String.valueOf(quantityColumn))) {
                problems.add("'" + tradeDateColumn + "' cannot also be the trade date");
            }
        }
        return problems;
    }

    /** For audit entries: symbol='Ticker' settled shares='Qty Settled' trade date='Trade Dt'. */
    public String describe() {
        String text = "symbol='" + symbolColumn + "' settled shares='" + quantityColumn + "'";
        if (tradeDateColumn != null) {
            text = text + " trade date='" + tradeDateColumn + "'";
        }
        return text;
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.strip();
    }

}
