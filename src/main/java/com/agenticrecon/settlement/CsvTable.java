package com.agenticrecon.settlement;

import java.util.List;

/**
 * A CSV file split into its header and rows, before anything is known about
 * which column means what.
 *
 * @param header column names from the first non-blank line, as written (stripped)
 * @param rows   every non-blank line after the header, in file order
 */
public record CsvTable(List<String> header, List<CsvRow> rows) {

    /**
     * One line of the file.
     *
     * @param lineNumber the line in the file, counting from 1, for error messages
     * @param fields     the values, stripped and unquoted; empty when {@code problem} is set
     * @param problem    why the line could not be split into fields, or null
     */
    public record CsvRow(int lineNumber, List<String> fields, String problem) {
    }

    /** Position of the named column, matched ignoring case, or -1 if there is none. */
    public int indexOf(String columnName) {
        if (columnName == null) {
            return -1;
        }
        for (int i = 0; i < header.size(); i++) {
            if (header.get(i).equalsIgnoreCase(columnName.strip())) {
                return i;
            }
        }
        return -1;
    }

}
