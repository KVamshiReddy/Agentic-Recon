package com.agenticrecon.settlement;

import com.agenticrecon.common.error.BadRequestException;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Splits a CSV file into a header and rows. Knows nothing about settlement:
 * which column is which is decided afterwards, from the header.
 *
 * Supports quoted fields ({@code "Apple, Inc."}, with {@code ""} for a quote
 * inside one), but not a quoted field running over several lines. Blank lines
 * are skipped. A UTF-8 byte order mark at the start is ignored.
 */
public final class CsvReader {

    static final int MAX_ROWS = 10_000;
    static final int MAX_COLUMNS = 100;
    static final int MAX_COLUMN_NAME_LENGTH = 200;

    private CsvReader() {
    }

    public static CsvTable read(byte[] content) {
        List<String> header = null;
        List<CsvTable.CsvRow> rows = new ArrayList<>();
        int lineNumber = 0;

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new ByteArrayInputStream(content), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                if (lineNumber == 1 && line.startsWith("﻿")) {
                    line = line.substring(1);
                }
                if (line.isBlank()) {
                    continue;
                }

                List<String> fields = split(line);
                if (header == null) {
                    if (fields == null) {
                        throw new BadRequestException("The header row (line " + lineNumber + ") has an unclosed quote");
                    }
                    header = checkedHeader(fields);
                    continue;
                }

                if (rows.size() >= MAX_ROWS) {
                    throw new BadRequestException("Settlement file has more than " + MAX_ROWS + " rows");
                }
                if (fields == null) {
                    rows.add(new CsvTable.CsvRow(lineNumber, List.of(), "unclosed quote"));
                } else {
                    rows.add(new CsvTable.CsvRow(lineNumber, fields, null));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read settlement file", e);
        }

        if (header == null) {
            throw new BadRequestException("Settlement file is empty");
        }
        return new CsvTable(header, rows);
    }

    /**
     * Splits one line on commas outside quotes, and strips each field.
     * Returns null if a quote is left open at the end of the line.
     */
    static List<String> split(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;

        int i = 0;
        while (i < line.length()) {
            char c = line.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    boolean escapedQuote = i + 1 < line.length() && line.charAt(i + 1) == '"';
                    if (escapedQuote) {
                        current.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    current.append(c);
                }
            } else if (c == '"') {
                inQuotes = true;
            } else if (c == ',') {
                fields.add(current.toString().strip());
                current.setLength(0);
            } else {
                current.append(c);
            }
            i++;
        }

        if (inQuotes) {
            return null;
        }
        fields.add(current.toString().strip());
        return fields;
    }

    /**
     * Column names must be unique (ignoring case), so a mapping can name a
     * column unambiguously. Blank names are allowed (a trailing comma is
     * common) but such a column can't be chosen.
     */
    private static List<String> checkedHeader(List<String> names) {
        if (names.size() > MAX_COLUMNS) {
            throw new BadRequestException("The header has " + names.size() + " columns; at most "
                    + MAX_COLUMNS + " are supported");
        }
        Set<String> seen = new HashSet<>();
        for (String name : names) {
            if (name.length() > MAX_COLUMN_NAME_LENGTH) {
                throw new BadRequestException("A column name in the header is longer than "
                        + MAX_COLUMN_NAME_LENGTH + " characters");
            }
            if (name.isEmpty()) {
                continue;
            }
            if (!seen.add(name.toLowerCase(Locale.ROOT))) {
                throw new BadRequestException("The column '" + name + "' appears twice in the header");
            }
        }
        return List.copyOf(names);
    }

}
