package com.agenticrecon.settlement;

import com.agenticrecon.common.error.BadRequestException;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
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
    void acceptsANetSoldPosition() {
        assertThat(parse("symbol,settled_shares\nAAPL,-1.25\n").get(0).settledShares()).hasToString("-1.25");
    }

    @Test
    void reportsEveryBadLineWithItsNumber() {
        BadRequestException ex = catchThrowableOfType(BadRequestException.class, () -> parse("""
                symbol,settled_shares
                AAPL,1.234
                aapl,1.00
                MSFT,1.2.3
                TSLA,abc
                NVDA,1.00
                NVDA,2.00
                AMD,1,2
                """));

        assertThat(ex.getMessage()).contains("6 invalid line(s)");
        assertThat(ex.errors()).containsExactly(
                "line 2: 1.234 has more than 2 decimal places",
                "line 3: invalid symbol 'aapl'",
                "line 4: '1.2.3' is not a number",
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

    @Test
    void columnsMayBeInAnyOrderWithOtherColumnsAndKnownNames() {
        List<SettlementCsvParser.Row> rows = parse("""
                Account,Qty Settled,Trade Dt,Ticker
                ACC-1,12.34,2026-12-10,AAPL
                ACC-1,0.5,2026-12-10,MSFT
                """);

        assertThat(rows).extracting(SettlementCsvParser.Row::symbol).containsExactly("AAPL", "MSFT");
        assertThat(rows.get(1).settledShares()).hasToString("0.50");
    }

    @Test
    void quotedFieldsAreUnquoted() {
        List<SettlementCsvParser.Row> rows = parse("""
                "Security Name",symbol,settled_shares
                "Apple, Inc.",AAPL,"1.50"
                "The ""Big"" One",MSFT,2
                """);

        assertThat(rows).extracting(SettlementCsvParser.Row::symbol).containsExactly("AAPL", "MSFT");
        assertThat(rows.get(0).settledShares()).hasToString("1.50");
    }

    @Test
    void anUnclosedQuoteIsReportedWithItsLine() {
        BadRequestException ex = catchThrowableOfType(BadRequestException.class,
                () -> parse("symbol,settled_shares\nAAPL,1.00\n\"MSFT,2.00\n"));

        assertThat(ex.errors()).containsExactly("line 3: unclosed quote");
    }

    @Test
    void aPlainQuantityColumnIsNotTakenForTheSettledShares() {
        assertThatThrownBy(() -> parse("Ticker,Quantity\nAAPL,1.00\n"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("No column is recognised as the settled shares")
                .hasMessageContaining("'Ticker', 'Quantity'");
    }

    @Test
    void twoColumnsThatBothLookLikeTheSymbolAreRejected() {
        assertThatThrownBy(() -> parse("symbol,ticker,settled_shares\nAAPL,AAPL,1.00\n"))
                .hasMessageContaining("Columns 'symbol', 'ticker' all look like the symbol");
    }

    @Test
    void duplicateColumnNamesAreRejected() {
        assertThatThrownBy(() -> parse("symbol,settled_shares,Symbol\nAAPL,1.00,AAPL\n"))
                .hasMessageContaining("The column 'Symbol' appears twice in the header");
    }

    @Test
    void everyRowMustBeForTheTradeDateBeingLoaded() {
        CsvTable table = CsvReader.read("""
                Ticker,Trade Dt,Qty Settled
                AAPL,2026-12-10,1.00
                MSFT,20261210,2.00
                NVDA,12/10/2026,3.00
                AMD,2026-12-11,4.00
                TSLA,tomorrow,5.00
                """.getBytes(StandardCharsets.UTF_8));
        ColumnMapping mapping = KnownColumns.detect(table.header()).mapping();

        SettlementCsvParser.Validation validation =
                SettlementCsvParser.validate(table, mapping, 2, LocalDate.parse("2026-12-10"));

        assertThat(validation.rows()).extracting(SettlementCsvParser.Row::symbol)
                .containsExactly("AAPL", "MSFT", "NVDA");
        assertThat(validation.lines()).containsExactly(2, 3, 4);
        assertThat(validation.errors()).containsExactly(
                "line 5: trade date 2026-12-11 is not 2026-12-10, the trade date being loaded",
                "line 6: 'tomorrow' is not a date (use 2026-12-10, 20261210 or 12/10/2026)");
    }

    @Test
    void aMappingNamesColumnsThatExistAndDiffer() {
        CsvTable table = CsvReader.read("Sec,Units\nAAPL,1\n".getBytes(StandardCharsets.UTF_8));

        assertThat(new ColumnMapping("Sec", "Units", null).problems(table)).isEmpty();
        assertThat(new ColumnMapping("sec", " UNITS ", "").problems(table)).isEmpty();
        assertThat(new ColumnMapping("Sec", "Sec", null).problems(table))
                .containsExactly("'Sec' cannot be both the symbol and the settled shares");
        assertThat(new ColumnMapping(null, "Price", null).problems(table))
                .containsExactly("Choose the column that holds the symbol", "The file has no column 'Price'");
    }

    @Test
    void theHeaderSignatureIgnoresCaseAndPunctuationButNotOrder() {
        String signature = KnownColumns.signature(List.of("Qty Settled", "Ticker"));

        assertThat(KnownColumns.signature(List.of("qty_settled", "TICKER"))).isEqualTo(signature);
        assertThat(KnownColumns.signature(List.of("Ticker", "Qty Settled"))).isNotEqualTo(signature);
    }

}
