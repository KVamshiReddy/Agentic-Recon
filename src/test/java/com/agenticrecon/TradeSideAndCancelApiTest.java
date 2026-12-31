package com.agenticrecon;

import com.agenticrecon.audit.AuditLog;
import com.agenticrecon.audit.AuditService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Sells count as minus, a day's position can be negative or net to zero, and a
 * cancelled fill stays listed but stops counting.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class TradeSideAndCancelApiTest extends ApiTestSupport {

    @Autowired
    private AuditService auditService;

    @Test
    void sellsAreSubtractedFromThePosition() throws Exception {
        String date = "2026-08-03";
        fill(date, "side_buy_1", "AAPL", "BUY", "1.00000000").andExpect(status().isCreated());
        fill(date, "side_sell_1", "AAPL", "SELL", "0.40000000").andExpect(status().isCreated());
        generateSettlement(date, "");

        mvc.perform(get("/api/positions?tradeDate=" + date))
                .andExpect(jsonPath("$[0].symbol").value("AAPL"))
                .andExpect(jsonPath("$[0].internalPosition").value("0.60000000"))
                .andExpect(jsonPath("$[0].settlementPosition").value("0.60"))
                .andExpect(jsonPath("$[0].matched").value(true));
        mvc.perform(get("/api/trades?tradeDate=" + date + "&sort=id,asc"))
                .andExpect(jsonPath("$.content[1].side").value("SELL"))
                .andExpect(jsonPath("$.content[1].shares").value("0.40000000"));
    }

    @Test
    void aNetSoldPositionSettlesNegativeAndOnlyRoundingRemains() throws Exception {
        String date = "2026-08-04";
        fill(date, "side_sell_2", "MSFT", "SELL", "0.26392188").andExpect(status().isCreated());
        generateSettlement(date, "");

        mvc.perform(post("/api/runs?tradeDate=" + date))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.roundingBreaks").value(1))
                .andExpect(jsonPath("$.criticalBreaks").value(0))
                .andExpect(jsonPath("$.autoResolved").value(1));
        mvc.perform(get("/api/positions?tradeDate=" + date))
                .andExpect(jsonPath("$[0].internalPosition").value("-0.26392188"))
                .andExpect(jsonPath("$[0].settlementPosition").value("-0.26"));
    }

    @Test
    void buysAndSellsThatNetToZeroAreNoBreak() throws Exception {
        String date = "2026-08-05";
        fill(date, "side_buy_3", "NVDA", "BUY", "0.75000000").andExpect(status().isCreated());
        fill(date, "side_sell_3", "NVDA", "SELL", "0.75000000").andExpect(status().isCreated());
        generateSettlement(date, "");

        mvc.perform(post("/api/runs?tradeDate=" + date))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.breaksDetected").value(0));
    }

    @Test
    void aFillAPersonAddsIsAudited() throws Exception {
        fill("2026-08-18", "by_hand", "AAPL", "BUY", "1.00000000").andExpect(status().isCreated());
        // Sent again: nothing is recorded, so nothing is audited.
        fill("2026-08-18", "by_hand", "AAPL", "BUY", "1.00000000").andExpect(status().isOk());

        List<AuditLog> trail = auditService.trail(signedIn(ADMIN).companyId(), AuditService.ENTITY_TRADE, "by_hand");
        assertThat(trail).hasSize(1);
        assertThat(trail.get(0).getAction()).isEqualTo("RECORDED");
        assertThat(trail.get(0).getActor()).isEqualTo(ADMIN);
        assertThat(trail.get(0).getDetail()).contains("2026-08-18").contains("BUY 1").contains("AAPL");
    }

    @Test
    void sideMustBeBuyOrSell() throws Exception {
        fill("2026-08-06", "side_bad", "AAPL", "SHORT", "1.00000000").andExpect(status().isBadRequest());
    }

    @Test
    void cancelledFillStopsCountingAndARerunSeesIt() throws Exception {
        String date = "2026-08-07";
        fill(date, "cancel_aapl", "AAPL", "BUY", "1.00000000").andExpect(status().isCreated());
        fill(date, "cancel_msft", "MSFT", "BUY", "2.00000000").andExpect(status().isCreated());
        generateSettlement(date, "");
        mvc.perform(post("/api/runs?tradeDate=" + date))
                .andExpect(jsonPath("$.breaksDetected").value(0));

        cancel("cancel_aapl", date, "Booked twice by the order router")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("CANCELLED"))
                .andExpect(jsonPath("$.rerunNeeded").value(true));
        // A second cancel changes nothing.
        cancel("cancel_aapl", date, "again")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("ALREADY_CANCELLED"));

        mvc.perform(get("/api/trades?tradeDate=" + date + "&symbol=AAPL"))
                .andExpect(jsonPath("$.content[0].cancelled").value(true))
                .andExpect(jsonPath("$.content[0].cancelledBy").value(ADMIN))
                .andExpect(jsonPath("$.content[0].cancelReason").value("Booked twice by the order router"));

        // Settlement still has AAPL; the ledger no longer does.
        mvc.perform(post("/api/runs?tradeDate=" + date))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.missingBreaks").value(1))
                .andExpect(jsonPath("$.superseded").value(0));
    }

    @Test
    void cancelNeedsAReasonAndAnExistingFill() throws Exception {
        String date = "2026-08-10";
        fill(date, "cancel_checks", "AAPL", "BUY", "1.00000000").andExpect(status().isCreated());

        cancel("cancel_checks", date, " ").andExpect(status().isBadRequest());
        cancel("no_such_fill", date, "typo").andExpect(status().isNotFound());
        cancel("cancel_checks", "2026-08-11", "wrong date").andExpect(status().isNotFound());
    }

    @Test
    void cancelOnAnUnreconciledDateNeedsNoRerun() throws Exception {
        String date = "2026-08-12";
        fill(date, "cancel_fresh", "AAPL", "BUY", "1.00000000").andExpect(status().isCreated());

        cancel("cancel_fresh", date, "Sent by mistake")
                .andExpect(jsonPath("$.rerunNeeded").value(false));
    }

    private ResultActions fill(String date, String fillId, String symbol, String side, String shares)
            throws Exception {
        String body = """
                {"fillId":"%s","userId":"user_1","symbol":"%s","side":"%s","shares":"%s",
                 "price":"100","notional":"100","tradeDate":"%s"}
                """.formatted(fillId, symbol, side, shares, date);
        return mvc.perform(post("/api/trades").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions cancel(String fillId, String date, String reason) throws Exception {
        String body = "{\"reason\":\"" + reason + "\"}";
        return mvc.perform(post("/api/trades/" + fillId + "/cancel?tradeDate=" + date)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

}
