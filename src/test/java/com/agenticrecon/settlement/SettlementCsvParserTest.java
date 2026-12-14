package com.agenticrecon.settlement;

import com.agenticrecon.common.error.BadRequestException;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class SettlementCsvParserTest {

    /** Parses at 2 decimal places, the default settlement precision. */
    private static List<SettlementCsvParser.Row> parse(String csv) {
        return parse(csv, 2);
    }

    private static List<SettlementCsvParser.Row> parse(String csv, int settlementScale) {
        return SettlementCsvParser.parse(new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)), settlementScale);
    }

    @Test
    void parsesValidFile() {
        List<SettlementCsvParser.Row> rows = parse("""
                ﻿symbol, settled_shares

                AAPL,12.34
                MSFT , 0.5
                BRK.B,3
                """);

        assertThat(rows).extracting(SettlementCsvParser.Row::symbol).containsExactly("AAPL", "MSFT", "BRK.B");
        assertThat(rows.get(1).settledShares()).hasToString("0.50");
        assertThat(rows.get(2).settledShares()).hasToString("3.00");
    }

    @Test
    void reportsEveryBadLineWithItsNumber() {
        BadRequestException ex = catchThrowableOfType(BadRequestException.class, () -> parse("""
                symbol,settled_shares
                AAPL,1.234
                aapl,1.00
                MSFT,-1
                TSLA,abc
                NVDA,1.00
                NVDA,2.00
                AMD,1,2
                """));

        assertThat(ex.getMessage()).contains("6 invalid line(s)");
        assertThat(ex.errors()).containsExactly(
                "line 2: 1.234 has more than 2 decimal places",
                "line 3: invalid symbol 'aapl'",
                "line 4: settled shares cannot be negative",
                "line 5: 'abc' is not a number",
                "line 7: duplicate symbol NVDA",
                "line 8: expected 2 columns, found 3");
    }

    @Test
    void trailingZerosBeyondTwoPlacesAreAccepted() {
        assertThat(parse("symbol,settled_shares\nAAPL,1.5000\n").get(0).settledShares()).hasToString("1.50");
    }

    @Test
    void requiresHeader() {
        assertThatThrownBy(() -> parse("AAPL,1.00\n"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("header");
    }

    @Test
    void rejectsEmptyFiles() {
        assertThatThrownBy(() -> parse("")).hasMessageContaining("empty");
        assertThatThrownBy(() -> parse("symbol,settled_shares\n")).hasMessageContaining("no positions");
    }

    @Test
    void wholeShareSettlementRejectsAnyDecimals() {
        BadRequestException ex = catchThrowableOfType(BadRequestException.class,
                () -> parse("symbol,settled_shares\nAAPL,3\nMSFT,1.5\n", 0));

        assertThat(ex.errors()).containsExactly("line 3: 1.5 has more than 0 decimal places");
    }

    @Test
    void finerSettlementPrecisionIsAccepted() {
        List<SettlementCsvParser.Row> rows = parse("symbol,settled_shares\nAAPL,1.234567\nMSFT,2\n", 6);

        assertThat(rows.get(0).settledShares()).hasToString("1.234567");
        assertThat(rows.get(1).settledShares()).hasToString("2.000000");
    }

}
