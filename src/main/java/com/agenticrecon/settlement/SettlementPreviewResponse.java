package com.agenticrecon.settlement;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.util.List;

/**
 * What a settlement file would load, before anything is saved: the columns it
 * would be read with, a sample of the positions, and every problem.
 *
 * To load it, send the same file to {@code POST /api/settlements/upload} with
 * the mapping's columns and {@code fileHash}, after a person has checked them.
 *
 * @param fileHash      SHA-256 of the file; the upload refuses a different file
 * @param columns       the header, as written in the file
 * @param mapping       the columns the file would be read with, or null if they must be chosen
 * @param mappingSource where the mapping came from; AI suggestions must be checked
 * @param mappingNote   a sentence on the mapping: why it was chosen, or why there is none
 * @param totalRows     rows in the file, not counting the header and blank lines
 * @param validRows     rows that would load
 * @param sample        the first valid rows, as they would be stored
 * @param errorCount    invalid rows
 * @param errors        the first invalid rows, with line numbers
 * @param ready         true when the file can be loaded as it is
 */
public record SettlementPreviewResponse(
        LocalDate tradeDate,
        String fileName,
        String fileHash,
        List<String> columns,
        ColumnMapping mapping,
        MappingSource mappingSource,
        @Schema(nullable = true) String mappingNote,
        int totalRows,
        int validRows,
        List<PreviewRow> sample,
        int errorCount,
        List<String> errors,
        boolean ready
) {

    /** One position as it would be stored; settledShares at the profile's settlement scale. */
    public record PreviewRow(int line, String symbol, String settledShares) {
    }

}
