package com.agenticrecon;

import com.jayway.jsonpath.JsonPath;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Shared helpers for tests that drive the real HTTP API against an in-memory
 * database. Test classes share one database per Spring context, so every test
 * uses its own trade date and never depends on another test's data.
 */
@AutoConfigureMockMvc
public abstract class ApiTestSupport {

    protected static final String H2_OPTIONS = ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1";

    @Autowired
    protected MockMvc mvc;

    protected ResultActions postTrade(String tradeDate, String fillId, String symbol, String shares) throws Exception {
        BigDecimal price = new BigDecimal("100");
        String body = """
                {"fillId":"%s","userId":"user_1","symbol":"%s","shares":%s,
                 "price":%s,"notional":%s,"tradeDate":"%s"}
                """.formatted(fillId, symbol, shares, price, new BigDecimal(shares).multiply(price), tradeDate);
        return mvc.perform(post("/api/trades").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    protected void trade(String tradeDate, String symbol, String shares) throws Exception {
        postTrade(tradeDate, "fill_" + symbol + "_" + shares + "_" + tradeDate, symbol, shares)
                .andExpect(status().isCreated());
    }

    /** Generates settlement; {@code faults} is a query string such as "critical=1&phantom=1". */
    protected void generateSettlement(String tradeDate, String faults) throws Exception {
        mvc.perform(post("/api/settlements/generate?tradeDate=" + tradeDate + "&" + faults))
                .andExpect(status().isOk());
    }

    /** Runs reconciliation and returns the run id. */
    protected String runReconciliation(String tradeDate) throws Exception {
        String json = mvc.perform(post("/api/runs?tradeDate=" + tradeDate))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.runId");
    }

    protected String json(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }

}
