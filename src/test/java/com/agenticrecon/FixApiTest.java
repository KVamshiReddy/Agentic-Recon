package com.agenticrecon;

import com.agenticrecon.auth.Role;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Which fixes are proposed for a break, who may approve one, and what approving does. */
@SpringBootTest(properties = "test.database=fix-test")
@Import(TestcontainersConfiguration.class)
class FixApiTest extends ApiTestSupport {

    @Test
    void anApprovedDuplicateIsCancelledAndTheBreakClears() throws Exception {
        String date = "2026-10-05";
        String breakId = duplicateBreak(date);

        fixes(breakId)
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].kind").value("CANCEL_DUPLICATE"))
                .andExpect(jsonPath("$[0].fillId").value("copy-" + date))
                .andExpect(jsonPath("$[0].explanation").value(containsString("original-" + date)));

        approveDuplicate(breakId, date, "copy-" + date)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reconciled").value(true))
                .andExpect(jsonPath("$.cleared").value(true));

        assertThat(openBreaks(date, "AAPL")).isEmpty();
        String audit = json(mvc.perform(get("/api/breaks/" + breakId + "/audit")));
        List<String> notes = JsonPath.read(audit, "$[?(@.action == 'FIX_APPROVED' && @.actor == 'alice')].detail");
        assertThat(notes).hasSize(1);
        assertThat(notes.get(0)).contains("copy-" + date);
    }

    @Test
    void aFillOnTheWrongDateIsMovedAndBothBreaksClear() throws Exception {
        String wrong = "2026-10-06";
        String right = "2026-10-07";
        // The clearing house settled this fill on the right date...
        postTrade(right, "booked-right", "NVDA", "3.00000000").andExpect(status().isCreated());
        trade(right, "MSFT", "1.00000000");
        generateSettlement(right, "");
        cancel(right, "booked-right");
        // ...but our ledger has it a day early.
        trade(wrong, "MSFT", "1.00000000");
        generateSettlement(wrong, "");
        postTrade(wrong, "misdated", "NVDA", "3.00000000").andExpect(status().isCreated());
        runReconciliation(wrong);
        runReconciliation(right);
        String onWrong = openBreaks(wrong, "NVDA").get(0);
        String onRight = openBreaks(right, "NVDA").get(0);

        // The same fix, seen from either break.
        for (String breakId : List.of(onWrong, onRight)) {
            fixes(breakId)
                    .andExpect(jsonPath("$.length()").value(1))
                    .andExpect(jsonPath("$[0].kind").value("MOVE_TRADE_DATE"))
                    .andExpect(jsonPath("$[0].fillId").value("misdated"))
                    .andExpect(jsonPath("$[0].tradeDate").value(wrong))
                    .andExpect(jsonPath("$[0].moveTo").value(right));
        }

        approveMove(onRight, "misdated", wrong, "2026-10-08").andExpect(status().isConflict());
        approveMove(onRight, "misdated", wrong, right)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cleared").value(true));
        assertThat(openBreaks(wrong, "NVDA")).isEmpty();
        assertThat(openBreaks(right, "NVDA")).isEmpty();
    }

    @Test
    void lookAlikeFillsThatWouldNotCloseTheGapAreNotProposed() throws Exception {
        String date = "2026-10-08";
        postTrade(date, "same-1", "AAPL", "2.00000000").andExpect(status().isCreated());
        postTrade(date, "same-2", "AAPL", "2.00000000").andExpect(status().isCreated());
        generateSettlement(date, "");
        trade(date, "AAPL", "5.00000000");
        runReconciliation(date);

        fixes(openBreaks(date, "AAPL").get(0)).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void sameSizedFillsOfDifferentClientsAreNotADuplicate() throws Exception {
        String date = "2026-10-09";
        postTrade(date, "client-1", "AAPL", "2.00000000").andExpect(status().isCreated());
        generateSettlement(date, "");
        mvc.perform(post("/api/trades").contentType(MediaType.APPLICATION_JSON).content("""
                {"fillId":"client-2","userId":"user_2","symbol":"AAPL","shares":2.00000000,
                 "price":100,"notional":200,"tradeDate":"%s"}""".formatted(date))).andExpect(status().isCreated());
        runReconciliation(date);

        fixes(openBreaks(date, "AAPL").get(0)).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void aDustFillIsNotBlamedForAGapItDoesNotExplain() throws Exception {
        String date = "2026-10-13";
        trade(date, "AAPL", "1.00000000");
        generateSettlement(date, "");
        // The gap is 0.0052, just over the rounding threshold. Cancelling one 0.0004 copy would
        // bring it under the threshold without explaining it.
        trade(date, "AAPL", "0.00440000");
        postTrade(date, "dust-1", "AAPL", "0.00040000").andExpect(status().isCreated());
        postTrade(date, "dust-2", "AAPL", "0.00040000").andExpect(status().isCreated());
        runReconciliation(date);

        fixes(openBreaks(date, "AAPL").get(0)).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void aFixIsRefusedOnceTheLedgerHasChanged() throws Exception {
        String date = "2026-10-14";
        String breakId = duplicateBreak(date);
        cancel(date, "copy-" + date);

        approveDuplicate(breakId, date, "copy-" + date).andExpect(status().isConflict());
        approveDuplicate(breakId, date, "original-" + date).andExpect(status().isConflict());
    }

    @Test
    void onlyProposedFillsCanBeFixed() throws Exception {
        String date = "2026-10-15";
        String breakId = duplicateBreak(date);

        approveDuplicate(breakId, date, "original-" + date).andExpect(status().isConflict());
        assertThat(openBreaks(date, "AAPL")).hasSize(1);
    }

    @Test
    void apiKeysCannotApproveAFix() throws Exception {
        String date = "2026-10-16";
        String breakId = duplicateBreak(date);
        String created = json(mvc.perform(post("/api/admin/api-keys").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"fix-test\",\"role\":\"" + Role.OPERATOR.name() + "\"}")));
        String key = JsonPath.read(created, "$.key");

        anonymous.perform(post("/api/breaks/" + breakId + "/fixes/approve")
                        .header("Authorization", "Bearer " + key).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kind\":\"CANCEL_DUPLICATE\",\"fillId\":\"copy-" + date
                                + "\",\"tradeDate\":\"" + date + "\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value(containsString("people only")));
        assertThat(openBreaks(date, "AAPL")).hasSize(1);
    }

    @Test
    void anotherCompanysBreakIsNotFound() throws Exception {
        String breakId = duplicateBreak("2026-10-19");
        ensureCompany("OTHER", "olga");

        mvcAs("olga").perform(get("/api/breaks/" + breakId + "/fixes")).andExpect(status().isNotFound());
    }

    // --- helpers ---

    /** Settled once, recorded twice. */
    private String duplicateBreak(String date) throws Exception {
        postTrade(date, "original-" + date, "AAPL", "2.00000000").andExpect(status().isCreated());
        generateSettlement(date, "");
        postTrade(date, "copy-" + date, "AAPL", "2.00000000").andExpect(status().isCreated());
        runReconciliation(date);
        return openBreaks(date, "AAPL").get(0);
    }

    private void cancel(String date, String fillId) throws Exception {
        mvc.perform(post("/api/trades/" + fillId + "/cancel?tradeDate=" + date)
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"test\"}")).andExpect(status().isOk());
    }

    private ResultActions fixes(String breakId) throws Exception {
        return mvc.perform(get("/api/breaks/" + breakId + "/fixes")).andExpect(status().isOk());
    }

    private ResultActions approveDuplicate(String breakId, String date, String fillId) throws Exception {
        return approve(breakId, "{\"kind\":\"CANCEL_DUPLICATE\",\"fillId\":\"" + fillId
                + "\",\"tradeDate\":\"" + date + "\"}");
    }

    private ResultActions approveMove(String breakId, String fillId, String from, String to) throws Exception {
        return approve(breakId, "{\"kind\":\"MOVE_TRADE_DATE\",\"fillId\":\"" + fillId
                + "\",\"tradeDate\":\"" + from + "\",\"moveTo\":\"" + to + "\"}");
    }

    private ResultActions approve(String breakId, String body) throws Exception {
        return mvc.perform(post("/api/breaks/" + breakId + "/fixes/approve")
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private List<String> openBreaks(String date, String symbol) throws Exception {
        String page = json(mvc.perform(get("/api/breaks?open=true&tradeDate=" + date + "&symbol=" + symbol)));
        return JsonPath.read(page, "$.content[*].breakId");
    }

}
