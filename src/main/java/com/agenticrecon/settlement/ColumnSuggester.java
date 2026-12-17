package com.agenticrecon.settlement;

import java.util.List;

/**
 * Suggests which columns of an unfamiliar settlement file hold the symbol, the
 * settled shares and the trade date. Asked only when the column names are not
 * recognised and no mapping was saved for the header.
 *
 * A suggestion is only a suggestion: a person confirms it on the preview, and
 * the values are checked by {@link SettlementCsvParser} however the mapping
 * was found. See {@code AiConfig} for which implementation is used.
 */
public interface ColumnSuggester {

    /**
     * @param mapping the suggested columns, or null if there is no usable suggestion
     * @param note    what to tell the person: the reason for the suggestion, or why there is none
     */
    record Suggestion(ColumnMapping mapping, String note) {

        public static Suggestion none(String note) {
            return new Suggestion(null, note);
        }

    }

    /** False when no AI is configured, so callers can say so instead of trying. */
    boolean enabled();

    /**
     * @param table the file; implementations look only at the header and a few rows
     */
    Suggestion suggest(CsvTable table);

}
