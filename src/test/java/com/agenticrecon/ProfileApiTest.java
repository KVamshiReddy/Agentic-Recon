package com.agenticrecon;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The engine working at precisions other than 8dp against 2dp.
 *
 * These tests change the profile, so they run against their own database and
 * never affect the other API tests. Each test sets the profile it needs first.
 */
@SpringBootTest(properties = "test.database=profile-test")
@Import(TestcontainersConfiguration.class)
class ProfileApiTest extends ApiTestSupport {

    private void setProfile(int ledgerScale, int settlementScale, String rounding,
                            String roundingThreshold, String criticalThreshold) throws Exception {
        String body = """
                {"name":"Test profile","ledgerScale":%d,"settlementScale":%d,"settlementRounding":"%s",
                 "roundingThreshold":%s,"criticalThreshold":%s,"autoResolveEnabled":true,"actor":"ops"}
                """.formatted(ledgerScale, settlementScale, rounding, roundingThreshold, criticalThreshold);
        mvc.perform(put("/api/profile").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ledgerScale").value(ledgerScale))
                .andExpect(jsonPath("$.settlementScale").value(settlementScale));
    }

    @Test
    void sixDecimalBrokerAgainstTwoDecimalSettlementRoundingDown() throws Exception {
        String date = "2026-10-05";
        setProfile(6, 2, "DOWN", "0.01", "0.5");

        // A 7th decimal place is more than this ledger keeps.
        postTrade(date, "fill_too_precise", "AAPL", "1.1234567")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("more than 6 decimal places")));

        trade(date, "AAPL", "1.123456");
        trade(date, "MSFT", "2.5");

        mvc.perform(get("/api/trades?tradeDate=" + date + "&sort=symbol"))
                .andExpect(jsonPath("$.content[0].shares").value("1.123456"))
                .andExpect(jsonPath("$.content[1].shares").value("2.500000"));

        generateSettlement(date, "");

        // DOWN rounding: 1.123456 settles as 1.12, not 1.13.
        mvc.perform(get("/api/settlements?tradeDate=" + date))
                .andExpect(jsonPath("$[0].settledShares").value("1.12"))
                .andExpect(jsonPath("$[1].settledShares").value("2.50"));

        mvc.perform(get("/api/positions?tradeDate=" + date))
                .andExpect(jsonPath("$[0].difference").value("0.003456"))
                .andExpect(jsonPath("$[0].category").value("ROUNDING"))
                .andExpect(jsonPath("$[1].matched").value(true));

        // The run records the settings it used.
        mvc.perform(post("/api/runs?tradeDate=" + date))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.roundingBreaks").value(1))
                .andExpect(jsonPath("$.autoResolved").value(1))
                .andExpect(jsonPath("$.profileCode").value("DEFAULT"))
                .andExpect(jsonPath("$.ledgerScale").value(6))
                .andExpect(jsonPath("$.settlementScale").value(2))
                .andExpect(jsonPath("$.roundingThreshold").value("0.01"))
                .andExpect(jsonPath("$.criticalThreshold").value("0.5"));
    }

    @Test
    void wholeShareClearingHouse() throws Exception {
        String date = "2026-10-06";
        setProfile(4, 0, "HALF_UP", "0.5", "2");

        trade(date, "AAPL", "3.4");   // settles as 3, difference 0.4
        trade(date, "MSFT", "7.5");   // settles as 8, difference -0.5

        // At whole shares, no shift lands strictly between 0.5 and 2 once rounding is added.
        mvc.perform(post("/api/settlements/generate?tradeDate=" + date + "&tolerance=1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("cannot be injected")));

        // AAPL is the first symbol, so it gets the critical fault: 3 + 20.
        generateSettlement(date, "critical=1");

        mvc.perform(get("/api/settlements?tradeDate=" + date))
                .andExpect(jsonPath("$[0].settledShares").value("23"))
                .andExpect(jsonPath("$[1].settledShares").value("8"));

        mvc.perform(post("/api/runs?tradeDate=" + date))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.criticalBreaks").value(1))
                .andExpect(jsonPath("$.roundingBreaks").value(1));

        mvc.perform(get("/api/breaks?tradeDate=" + date + "&category=ROUNDING"))
                .andExpect(jsonPath("$.content[0].difference").value("-0.5000"))
                .andExpect(jsonPath("$.content[0].settlementPosition").value("8"));

        MockMultipartFile file = new MockMultipartFile("file", "clearing.csv", "text/csv",
                "symbol,settled_shares\nAAPL,3.5\n".getBytes());
        mvc.perform(multipart("/api/settlements/upload").file(file)
                        .param("tradeDate", date).param("replace", "true").param("actor", "ops"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0]").value("line 2: 3.5 has more than 0 decimal places"));
    }

    @Test
    void invalidProfileIsRejectedWithEveryProblem() throws Exception {
        String body = """
                {"name":"Bad","ledgerScale":19,"settlementScale":-1,"settlementRounding":"UNNECESSARY",
                 "roundingThreshold":1,"criticalThreshold":0.5,"autoResolveEnabled":true,"actor":"ops"}
                """;
        mvc.perform(put("/api/profile").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", hasSize(4)));
    }

    @Test
    void everyChangeIsAudited() throws Exception {
        setProfile(5, 2, "HALF_UP", "0.005", "0.1");
        setProfile(3, 2, "HALF_UP", "0.005", "0.1");

        mvc.perform(get("/api/profile/history"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[-1:].action").value(contains("UPDATED")))
                .andExpect(jsonPath("$[-1:].actor").value(contains("ops")))
                .andExpect(jsonPath("$[-1:].detail").value(contains("ledgerScale 5 -> 3")));
    }

}
