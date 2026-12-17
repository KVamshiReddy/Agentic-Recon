package com.agenticrecon;

import com.agenticrecon.settlement.ColumnMapping;
import com.agenticrecon.settlement.ColumnSuggester;
import com.agenticrecon.settlement.CsvTable;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Settlement files with unfamiliar layouts, through the HTTP API: recognised
 * column names, the preview, AI suggestions (from a fake, never a real model),
 * confirming, and remembering the confirmed columns.
 */
@SpringBootTest(properties = "test.database=import-test")
@Import({TestcontainersConfiguration.class, SettlementImportApiTest.FakeAi.class})
class SettlementImportApiTest extends ApiTestSupport {

    /** A layout no rule recognises. The fake AI knows it; nothing else does. */
    private static final String UNKNOWN_LAYOUT = "Sec,Px,Units\nAAPL,189.45,1.23\nMSFT,410.10,2.00\n";

    /** Stands in for the AI: suggests Sec/Units for files that have them, nothing otherwise. */
    @TestConfiguration
    static class FakeAi {

        @Bean
        @Primary
        ColumnSuggester fakeColumnSuggester() {
            return new ColumnSuggester() {
                @Override
                public boolean enabled() {
                    return true;
                }

                @Override
                public Suggestion suggest(CsvTable table) {
                    if (table.indexOf("Sec") >= 0 && table.indexOf("Units") >= 0) {
                        return new Suggestion(new ColumnMapping("Sec", "Units", null), "Suggested by AI: fake");
                    }
                    return Suggestion.none("The AI could not tell which column is which.");
                }
            };
        }

    }

    private static MockMultipartFile csv(String content) {
        return new MockMultipartFile("file", "clearing.csv", "text/csv", content.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void recognisedColumnNamesLoadWithoutAPreview() throws Exception {
        String date = "2026-10-05";
        mvc.perform(multipart("/api/settlements/upload").file(csv("""
                        Account,Qty Settled,Trade Dt,Ticker
                        ACC-1,1.23,2026-10-05,AAPL
                        ACC-1,2,2026-10-05,MSFT
                        """)).param("tradeDate", date))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recordsWritten").value(2));

        mvc.perform(get("/api/settlements?tradeDate=" + date))
                .andExpect(jsonPath("$[*].symbol").value(contains("AAPL", "MSFT")))
                .andExpect(jsonPath("$[1].settledShares").value("2.00"));
    }

    @Test
    void rowsForAnotherTradeDateAreRefused() throws Exception {
        mvc.perform(multipart("/api/settlements/upload").file(csv("""
                        Ticker,Trade Dt,Qty Settled
                        AAPL,2026-10-06,1.00
                        MSFT,2026-10-07,2.00
                        """)).param("tradeDate", "2026-10-06"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0]").value(
                        "line 3: trade date 2026-10-07 is not 2026-10-06, the trade date being loaded"));
    }

    @Test
    void anUnknownLayoutNeedsItsColumnsChosen() throws Exception {
        mvc.perform(multipart("/api/settlements/upload").file(csv(UNKNOWN_LAYOUT)).param("tradeDate", "2026-10-08"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("preview the file to choose the columns")));
    }

    @Test
    void theAiSuggestionIsPreviewedConfirmedAndRemembered() throws Exception {
        String date = "2026-10-09";
        String preview = json(mvc.perform(multipart("/api/settlements/upload/preview")
                        .file(csv(UNKNOWN_LAYOUT)).param("tradeDate", date))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mappingSource").value("AI"))
                .andExpect(jsonPath("$.mapping.symbolColumn").value("Sec"))
                .andExpect(jsonPath("$.mapping.quantityColumn").value("Units"))
                .andExpect(jsonPath("$.mappingNote").value("Suggested by AI: fake"))
                .andExpect(jsonPath("$.columns").value(contains("Sec", "Px", "Units")))
                .andExpect(jsonPath("$.validRows").value(2))
                .andExpect(jsonPath("$.sample[0].line").value(2))
                .andExpect(jsonPath("$.sample[0].settledShares").value("1.23"))
                .andExpect(jsonPath("$.ready").value(true)));
        String fileHash = JsonPath.read(preview, "$.fileHash");

        // Previewing saves nothing.
        mvc.perform(get("/api/settlements?tradeDate=" + date)).andExpect(jsonPath("$", hasSize(0)));

        mvc.perform(multipart("/api/settlements/upload").file(csv(UNKNOWN_LAYOUT))
                        .param("tradeDate", date)
                        .param("symbolColumn", "Sec").param("quantityColumn", "Units")
                        .param("mappingSource", "AI").param("fileHash", fileHash))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recordsWritten").value(2));

        // The next file with this header is read the same way, no AI and no choosing.
        String nextDate = "2026-10-12";
        mvc.perform(multipart("/api/settlements/upload/preview").file(csv(UNKNOWN_LAYOUT)).param("tradeDate", nextDate))
                .andExpect(jsonPath("$.mappingSource").value("SAVED"))
                .andExpect(jsonPath("$.mappingNote").value(containsString(ADMIN + " confirmed")));
        mvc.perform(multipart("/api/settlements/upload").file(csv(UNKNOWN_LAYOUT)).param("tradeDate", nextDate))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recordsWritten").value(2));
    }

    @Test
    void savedColumnsBelongToOneCompany() throws Exception {
        String layout = "Sec,Units,Note\nAAPL,1.00,x\n";
        mvc.perform(multipart("/api/settlements/upload").file(csv(layout)).param("tradeDate", "2026-10-13")
                        .param("symbolColumn", "Sec").param("quantityColumn", "Units"))
                .andExpect(status().isOk());

        ensureCompany("GLOBEX", "hank");
        MockMvc otherCompany = mvcAs("hank");
        otherCompany.perform(multipart("/api/settlements/upload/preview").file(csv(layout))
                        .param("tradeDate", "2026-10-13"))
                .andExpect(jsonPath("$.mappingSource").value("AI"));
    }

    @Test
    void whenTheAiHasNoAnswerAPersonChooses() throws Exception {
        String layout = "Instrument,Amount\nAAPL,1.00\n";
        mvc.perform(multipart("/api/settlements/upload/preview").file(csv(layout)).param("tradeDate", "2026-10-14"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mappingSource").value("NONE"))
                .andExpect(jsonPath("$.mapping").isEmpty())
                .andExpect(jsonPath("$.mappingNote").value("The AI could not tell which column is which."))
                .andExpect(jsonPath("$.ready").value(false));

        // The person's choice is previewed with the same checks.
        mvc.perform(multipart("/api/settlements/upload/preview").file(csv(layout)).param("tradeDate", "2026-10-14")
                        .param("symbolColumn", "Instrument").param("quantityColumn", "Amount"))
                .andExpect(jsonPath("$.mappingSource").value("MANUAL"))
                .andExpect(jsonPath("$.ready").value(true));
    }

    @Test
    void aBadChoiceShowsItsProblemsAndCannotBeLoaded() throws Exception {
        String date = "2026-10-15";
        mvc.perform(multipart("/api/settlements/upload/preview").file(csv(UNKNOWN_LAYOUT)).param("tradeDate", date)
                        .param("symbolColumn", "Sec").param("quantityColumn", "Sec"))
                .andExpect(jsonPath("$.ready").value(false))
                .andExpect(jsonPath("$.errors[0]").value("'Sec' cannot be both the symbol and the settled shares"));

        // Price has more decimal places than settlement allows: every line is reported.
        mvc.perform(multipart("/api/settlements/upload/preview").file(csv("Sec,Px\nAAPL,189.455\nMSFT,410.123\n"))
                        .param("tradeDate", date).param("symbolColumn", "Sec").param("quantityColumn", "Px"))
                .andExpect(jsonPath("$.ready").value(false))
                .andExpect(jsonPath("$.errorCount").value(2))
                .andExpect(jsonPath("$.errors[1]").value("line 3: 410.123 has more than 2 decimal places"));

        mvc.perform(multipart("/api/settlements/upload").file(csv(UNKNOWN_LAYOUT)).param("tradeDate", date)
                        .param("symbolColumn", "Sec").param("quantityColumn", "Nope"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0]").value("The file has no column 'Nope'"));
    }

    @Test
    void aFileOtherThanTheOnePreviewedIsRefused() throws Exception {
        String date = "2026-10-16";
        String preview = json(mvc.perform(multipart("/api/settlements/upload/preview")
                .file(csv(UNKNOWN_LAYOUT)).param("tradeDate", date)));
        String fileHash = JsonPath.read(preview, "$.fileHash");

        mvc.perform(multipart("/api/settlements/upload").file(csv(UNKNOWN_LAYOUT + "NVDA,1,9.00\n"))
                        .param("tradeDate", date).param("symbolColumn", "Sec").param("quantityColumn", "Units")
                        .param("fileHash", fileHash))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("not the file that was previewed")));
    }

}
