package com.agenticrecon;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Two companies on one platform never see or touch each other's data. Every
 * read and every write is tried from the other company.
 */
@SpringBootTest(properties = "test.database=api-test")
@Import(TestcontainersConfiguration.class)
class TenantIsolationTest extends ApiTestSupport {

    private MockMvc amy;
    private MockMvc ben;

    @BeforeEach
    void twoCompanies() {
        ensureCompany("ALPHA", "amy");
        ensureCompany("BETA", "ben");
        amy = mvcAs("amy");
        ben = mvcAs("ben");
    }

    private static ResultActions postTrade(MockMvc as, String date, String fillId, String shares) throws Exception {
        String body = """
                {"fillId":"%s","userId":"user_1","symbol":"AAPL","shares":%s,"price":100,"notional":100,
                 "tradeDate":"%s"}""".formatted(fillId, shares, date);
        return as.perform(post("/api/trades").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void oneCompanySeesNoneOfTheOthersData() throws Exception {
        String date = "2026-08-03";
        postTrade(amy, date, "fill-amy-1", "1.00000000").andExpect(status().isCreated());
        amy.perform(post("/api/settlements/generate?tradeDate=" + date + "&critical=1")).andExpect(status().isOk());
        String runId = JsonPath.read(json(amy.perform(post("/api/runs?tradeDate=" + date))
                .andExpect(status().isCreated())), "$.runId");
        String breakId = JsonPath.read(json(amy.perform(get("/api/breaks?runId=" + runId))), "$.content[0].breakId");

        ben.perform(get("/api/trades?tradeDate=" + date)).andExpect(jsonPath("$.page.totalElements").value(0));
        ben.perform(get("/api/settlements?tradeDate=" + date)).andExpect(jsonPath("$.length()").value(0));
        ben.perform(get("/api/positions?tradeDate=" + date)).andExpect(jsonPath("$.length()").value(0));
        ben.perform(get("/api/runs?tradeDate=" + date)).andExpect(jsonPath("$.page.totalElements").value(0));
        ben.perform(get("/api/runs")).andExpect(jsonPath("$.page.totalElements").value(0));
        ben.perform(get("/api/breaks?tradeDate=" + date)).andExpect(jsonPath("$.page.totalElements").value(0));
        ben.perform(get("/api/breaks")).andExpect(jsonPath("$.page.totalElements").value(0));
        ben.perform(get("/api/overview?tradeDate=" + date))
                .andExpect(jsonPath("$.trades.fills").value(0))
                .andExpect(jsonPath("$.settlement.loaded").value(false))
                .andExpect(jsonPath("$.latestRun").doesNotExist())
                .andExpect(jsonPath("$.openBreaks").value(0))
                .andExpect(jsonPath("$.openBreaksAllDates").value(0));

        // The other company's ids look exactly like ids that do not exist.
        ben.perform(get("/api/runs/" + runId)).andExpect(status().isNotFound());
        ben.perform(post("/api/runs/" + runId + "/auto-resolve")).andExpect(status().isNotFound());
        ben.perform(get("/api/breaks/" + breakId)).andExpect(status().isNotFound());
        ben.perform(get("/api/breaks/" + breakId + "/audit")).andExpect(status().isNotFound());
        ben.perform(post("/api/breaks/" + breakId + "/close").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"not mine\"}"))
                .andExpect(status().isNotFound());
        ben.perform(post("/api/breaks/" + breakId + "/notes").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"not mine\"}"))
                .andExpect(status().isNotFound());

        // Untouched by the other company's attempts.
        amy.perform(get("/api/breaks/" + breakId + "/audit")).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void companiesWorkTheSameDayIndependently() throws Exception {
        String date = "2026-08-04";
        // The same fill id is a different fill in another company.
        postTrade(amy, date, "fill-shared", "1.00000000").andExpect(status().isCreated());
        postTrade(ben, date, "fill-shared", "2.00000000").andExpect(status().isCreated());
        postTrade(ben, date, "fill-shared", "2.00000000").andExpect(status().isOk());

        amy.perform(post("/api/settlements/generate?tradeDate=" + date)).andExpect(status().isOk());
        ben.perform(post("/api/settlements/generate?tradeDate=" + date)).andExpect(status().isOk());
        amy.perform(post("/api/runs?tradeDate=" + date)).andExpect(status().isCreated());
        ben.perform(post("/api/runs?tradeDate=" + date)).andExpect(status().isCreated());

        amy.perform(get("/api/positions?tradeDate=" + date)).andExpect(jsonPath("$[0].internalPosition").value("1.00000000"));
        ben.perform(get("/api/positions?tradeDate=" + date)).andExpect(jsonPath("$[0].internalPosition").value("2.00000000"));
    }

    @Test
    void eachCompanyHasItsOwnProfile() throws Exception {
        ben.perform(put("/api/profile").contentType(MediaType.APPLICATION_JSON).content("""
                        {"name":"Beta","ledgerScale":6,"settlementScale":2,"settlementRounding":"DOWN",
                         "roundingThreshold":0.01,"criticalThreshold":0.5,"autoResolveEnabled":true}"""))
                .andExpect(status().isOk());

        amy.perform(get("/api/profile"))
                .andExpect(jsonPath("$.code").value("ALPHA"))
                .andExpect(jsonPath("$.ledgerScale").value(8));
        ben.perform(get("/api/settings")).andExpect(jsonPath("$.ledgerScale").value(6));

        String date = "2026-08-05";
        postTrade(amy, date, "fill-8dp", "0.12345678").andExpect(status().isCreated());
        postTrade(ben, date, "fill-8dp", "0.12345678").andExpect(status().isBadRequest());

        ben.perform(get("/api/profile/history")).andExpect(jsonPath("$[-1:].actor").value(
                org.hamcrest.Matchers.contains("ben")));
        amy.perform(get("/api/profile/history")).andExpect(jsonPath("$.length()").value(1));
    }

}
