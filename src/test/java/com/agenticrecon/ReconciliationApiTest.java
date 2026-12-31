package com.agenticrecon;

import com.agenticrecon.reconciliation.ReconciliationRun;
import com.agenticrecon.reconciliation.ReconciliationRunRepository;
import com.agenticrecon.reconciliation.ReconciliationRunService;
import com.agenticrecon.reconciliation.RunStatus;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "test.database=api-test")
@Import(TestcontainersConfiguration.class)
class ReconciliationApiTest extends ApiTestSupport {

    @Autowired
    private ReconciliationRunRepository runRepository;

    @Autowired
    private ReconciliationRunService runService;

    @Test
    void endToEndProducesEveryBreakCategory() throws Exception {
        String date = "2026-11-02";
        trade(date, "AAPL", "1.23456789");
        trade(date, "AAPL", "2.00000000");
        trade(date, "AMZN", "0.50000000");
        trade(date, "MSFT", "0.12345678");
        trade(date, "NVDA", "0.33333333");
        trade(date, "TSLA", "4.00000001");

        // Symbols in order: AAPL left out, AMZN +0.05, MSFT +1.00, NVDA and TSLA only rounded, ADBE added.
        mvc.perform(post("/api/settlements/generate?tradeDate=" + date
                        + "&missing=1&tolerance=1&critical=1&phantom=1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.settlementDate").value("2026-11-03"))
                .andExpect(jsonPath("$.recordsWritten").value(5))
                .andExpect(jsonPath("$.injectedFaults", hasSize(4)));

        String runId = JsonPath.read(json(mvc.perform(post("/api/runs?tradeDate=" + date))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.settlementDate").value("2026-11-03"))
                .andExpect(jsonPath("$.symbolsCompared").value(6))
                .andExpect(jsonPath("$.breaksDetected").value(6))
                .andExpect(jsonPath("$.roundingBreaks").value(2))
                .andExpect(jsonPath("$.toleranceBreaks").value(1))
                .andExpect(jsonPath("$.criticalBreaks").value(1))
                .andExpect(jsonPath("$.missingBreaks").value(2))
                .andExpect(jsonPath("$.autoResolved").value(2))), "$.runId");

        mvc.perform(get("/api/breaks?open=true&runId=" + runId + "&sort=symbol"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(4))
                .andExpect(jsonPath("$.content[*].symbol").value(contains("AAPL", "ADBE", "AMZN", "MSFT")))
                .andExpect(jsonPath("$.content[*].category").value(
                        contains("MISSING_SETTLEMENT", "MISSING_INTERNAL", "TOLERANCE_EXCEEDED", "CRITICAL")))
                // Quantities are exact decimal strings; an absent side is null.
                .andExpect(jsonPath("$.content[0].internalPosition").value("3.23456789"))
                .andExpect(jsonPath("$.content[0].settlementPosition").doesNotExist())
                .andExpect(jsonPath("$.content[2].difference").value("-0.05000000"))
                .andExpect(jsonPath("$.content[2].status").value("UNDER_REVIEW"))
                .andExpect(jsonPath("$.content[3].status").value("ESCALATED"));

        mvc.perform(get("/api/breaks?category=ROUNDING&runId=" + runId))
                .andExpect(jsonPath("$.content[*].status").value(contains("AUTO_RESOLVED", "AUTO_RESOLVED")));

        mvc.perform(get("/api/positions?tradeDate=" + date))
                .andExpect(jsonPath("$", hasSize(6)))
                .andExpect(jsonPath("$[?(@.symbol=='NVDA')].difference").value(contains("0.00333333")))
                .andExpect(jsonPath("$[?(@.symbol=='NVDA')].category").value(contains("ROUNDING")))
                .andExpect(jsonPath("$[?(@.symbol=='AMZN')].category").value(contains("TOLERANCE_EXCEEDED")))
                .andExpect(jsonPath("$[?(@.symbol=='MSFT')].category").value(contains("CRITICAL")))
                .andExpect(jsonPath("$[?(@.symbol=='ADBE')].category").value(contains("MISSING_INTERNAL")));
    }

    @Test
    void rerunSupersedesOpenBreaksInsteadOfDuplicatingThem() throws Exception {
        String date = "2026-11-03";
        trade(date, "AAPL", "1.00000000");
        generateSettlement(date, "critical=1");

        String firstRun = runReconciliation(date);
        String firstBreak = JsonPath.read(json(mvc.perform(get("/api/breaks?runId=" + firstRun))),
                "$.content[0].breakId");

        String secondRun = runReconciliation(date);
        mvc.perform(get("/api/runs/" + secondRun)).andExpect(jsonPath("$.superseded").value(1));

        mvc.perform(get("/api/breaks?open=true&tradeDate=" + date))
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].runId").value(secondRun));

        mvc.perform(get("/api/breaks/" + firstBreak))
                .andExpect(jsonPath("$.status").value("SUPERSEDED"))
                .andExpect(jsonPath("$.resolutionNote").value("Superseded by run " + secondRun));

        mvc.perform(get("/api/breaks/" + firstBreak + "/audit"))
                .andExpect(jsonPath("$[*].action").value(contains("DETECTED", "SUPERSEDED")));
    }

    @Test
    void aRerunKeepsWhatAPersonDecidedAboutAnUnchangedBreak() throws Exception {
        String date = "2026-10-20";
        trade(date, "AAPL", "1.00000000");
        trade(date, "MSFT", "1.00000000");
        generateSettlement(date, "critical=2");
        runReconciliation(date);
        String closed = breakId(date, "AAPL");
        act(closed, "close", "Explained by the broker");
        act(breakId(date, "MSFT"), "review", "Asked the clearing house");

        // Twice, so the decision is also carried on from a break that got it from an earlier one.
        runReconciliation(date);
        runReconciliation(date);

        mvc.perform(get("/api/breaks?open=true&tradeDate=" + date))
                .andExpect(jsonPath("$.content[*].symbol").value(contains("MSFT")))
                .andExpect(jsonPath("$.content[0].status").value("UNDER_REVIEW"))
                .andExpect(jsonPath("$.content[0].resolutionNote").value(containsString("Asked the clearing house")));
        String latest = breakId(date, "AAPL");
        assertThat(latest).isNotEqualTo(closed);
        mvc.perform(get("/api/breaks/" + latest))
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.resolvedAt").exists())
                .andExpect(jsonPath("$.resolutionNote").value(
                        "Carried over from " + closed + ", unchanged in this run.\nExplained by the broker"));
        mvc.perform(get("/api/breaks/" + latest + "/audit"))
                .andExpect(jsonPath("$[*].action").value(contains("DETECTED", "CLOSED")))
                .andExpect(jsonPath("$[*].actor").value(contains("system", "system")));
    }

    @Test
    void aRerunKeepsPeoplesNotes() throws Exception {
        String date = "2026-10-27";
        trade(date, "AAPL", "1.00000000");
        generateSettlement(date, "critical=1");
        runReconciliation(date);
        String first = breakId(date, "AAPL");
        act(first, "notes", "Waiting for the broker");
        act(first, "notes", "The broker answers tomorrow");

        runReconciliation(date);
        runReconciliation(date);

        String prefix = "Carried over from " + first + ", unchanged in this run.\n";
        mvc.perform(get("/api/breaks/" + breakId(date, "AAPL") + "/audit"))
                .andExpect(jsonPath("$[?(@.action=='NOTE')].actor").value(contains("alice", "alice")))
                .andExpect(jsonPath("$[?(@.action=='NOTE')].detail").value(contains(
                        prefix + "Waiting for the broker", prefix + "The broker answers tomorrow")));
    }

    @Test
    void theOverviewSaysWhenTheFiguresChangedAfterTheRun() throws Exception {
        String date = "2026-10-28";
        trade(date, "AAPL", "1.00000000");
        generateSettlement(date, "");
        expectChangedSinceRun(date, false);
        runReconciliation(date);
        expectChangedSinceRun(date, false);

        trade(date, "MSFT", "5.00000000");
        expectChangedSinceRun(date, true);
        runReconciliation(date);
        expectChangedSinceRun(date, false);

        mvc.perform(post("/api/trades/fill_MSFT_5.00000000_" + date + "/cancel?tradeDate=" + date)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Booked twice\"}"))
                .andExpect(status().isOk());
        expectChangedSinceRun(date, true);
        runReconciliation(date);
        expectChangedSinceRun(date, false);

        uploadSettlement(date, "AAPL,1.00");
        expectChangedSinceRun(date, true);
    }

    private void expectChangedSinceRun(String date, boolean expected) throws Exception {
        mvc.perform(get("/api/overview?tradeDate=" + date))
                .andExpect(jsonPath("$.changedSinceRun").value(expected));
    }

    @Test
    void aClosedBreakComesBackWhenItsFiguresChange() throws Exception {
        String date = "2026-10-21";
        trade(date, "AAPL", "1.00000000");
        generateSettlement(date, "critical=1");
        runReconciliation(date);
        act(breakId(date, "AAPL"), "close", "Explained by the broker");

        trade(date, "AAPL", "5.00000000");
        runReconciliation(date);

        mvc.perform(get("/api/breaks/" + breakId(date, "AAPL")))
                .andExpect(jsonPath("$.status").value("ESCALATED"));
    }

    @Test
    void aClosedBreakThatWentAwayIsNewsWhenItReturns() throws Exception {
        String date = "2026-10-22";
        trade(date, "AAPL", "1.00000000");
        uploadSettlement(date, "AAPL,2.00");
        runReconciliation(date);
        act(breakId(date, "AAPL"), "close", "Explained by the broker");
        uploadSettlement(date, "AAPL,1.00");
        runReconciliation(date);

        uploadSettlement(date, "AAPL,2.00");
        runReconciliation(date);

        mvc.perform(get("/api/breaks/" + breakId(date, "AAPL")))
                .andExpect(jsonPath("$.status").value("ESCALATED"));
    }

    /** The symbol's latest break of the date. */
    private String breakId(String date, String symbol) throws Exception {
        String runId = JsonPath.read(json(mvc.perform(get("/api/overview?tradeDate=" + date))), "$.latestRun.runId");
        return JsonPath.read(json(mvc.perform(get("/api/breaks?runId=" + runId + "&symbol=" + symbol))),
                "$.content[0].breakId");
    }

    private void act(String breakId, String action, String note) throws Exception {
        mvc.perform(post("/api/breaks/" + breakId + "/" + action).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"" + note + "\"}"))
                .andExpect(status().isOk());
    }

    private void uploadSettlement(String date, String row) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "dtcc.csv", "text/csv",
                ("symbol,settled_shares\n" + row + "\n").getBytes());
        mvc.perform(multipart("/api/settlements/upload").file(file).param("tradeDate", date).param("replace", "true"))
                .andExpect(status().isOk());
    }

    @Test
    void operatorActionsFollowTheStateMachineAndAreAudited() throws Exception {
        String date = "2026-11-04";
        trade(date, "AAPL", "1.00000000");
        generateSettlement(date, "critical=1");
        String runId = runReconciliation(date);
        String breakId = JsonPath.read(json(mvc.perform(get("/api/breaks?runId=" + runId))), "$.content[0].breakId");

        mvc.perform(post("/api/breaks/" + breakId + "/review").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"Checking the fills\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNDER_REVIEW"));

        mvc.perform(post("/api/breaks/" + breakId + "/close").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"Late fill booked to next day\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.resolvedAt").exists());

        mvc.perform(post("/api/breaks/" + breakId + "/review").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"Reopen\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("is CLOSED and cannot be moved to UNDER_REVIEW")));

        mvc.perform(get("/api/breaks/" + breakId + "/audit"))
                .andExpect(jsonPath("$[*].action").value(contains("DETECTED", "UNDER_REVIEW", "CLOSED")))
                .andExpect(jsonPath("$[*].actor").value(contains("system", "alice", "alice")));
    }

    @Test
    void actionsRequireActorAndNote() throws Exception {
        String date = "2026-11-05";
        trade(date, "AAPL", "1.00000000");
        generateSettlement(date, "critical=1");
        String runId = runReconciliation(date);
        String breakId = JsonPath.read(json(mvc.perform(get("/api/breaks?runId=" + runId))), "$.content[0].breakId");

        mvc.perform(post("/api/breaks/" + breakId + "/close").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", hasItem(containsString("note"))));

        mvc.perform(post("/api/breaks/BRK-nope/close").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"x\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void duplicateFillIsRecordedOnce() throws Exception {
        String date = "2026-11-06";
        postTrade(date, "fill_dup", "AAPL", "1.5").andExpect(status().isCreated())
                .andExpect(jsonPath("$.result").value("RECORDED"));
        postTrade(date, "fill_dup", "AAPL", "1.5").andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("DUPLICATE"));

        mvc.perform(get("/api/trades?tradeDate=" + date))
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].shares").value("1.50000000"));
    }

    @Test
    void settlementIsLoadedOnceUnlessReplaced() throws Exception {
        String date = "2026-11-09";
        trade(date, "AAPL", "1.23456789");
        generateSettlement(date, "");

        mvc.perform(post("/api/settlements/generate?tradeDate=" + date))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("replace=true")));

        MockMultipartFile file = new MockMultipartFile("file", "dtcc.csv", "text/csv",
                "symbol,settled_shares\nAAPL,1.23\nMSFT,2.00\n".getBytes());
        mvc.perform(multipart("/api/settlements/upload").file(file)
                        .param("tradeDate", date).param("replace", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("FILE"))
                .andExpect(jsonPath("$.replaced").value(1))
                .andExpect(jsonPath("$.recordsWritten").value(2));

        mvc.perform(get("/api/settlements?tradeDate=" + date))
                .andExpect(jsonPath("$[*].symbol").value(contains("AAPL", "MSFT")))
                .andExpect(jsonPath("$[1].settledShares").value("2.00"));
    }

    @Test
    void invalidSettlementFileIsRejectedWithLineNumbers() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "bad.csv", "text/csv",
                "symbol,settled_shares\nAAPL,1.234\n".getBytes());
        mvc.perform(multipart("/api/settlements/upload").file(file)
                        .param("tradeDate", "2026-11-10"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0]").value("line 2: 1.234 has more than 2 decimal places"));
    }

    @Test
    void badInputIsRejectedWithClearErrors() throws Exception {
        mvc.perform(post("/api/trades/simulate?count=0&tradeDate=2026-11-11"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0]").value(containsString("count")));

        mvc.perform(post("/api/trades/simulate?tradeDate=2026-11-14"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("2026-11-14 is not a trading day (weekend)"));

        mvc.perform(get("/api/breaks?status=NOPE")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/breaks?sort=nope")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/runs/RUN-nope")).andExpect(status().isNotFound());

        postTrade("2026-11-11", "fill_bad", "aapl", "-1").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", hasSize(3)));
    }

    @Test
    void runWithoutSettlementIsRefused() throws Exception {
        trade("2026-11-12", "AAPL", "1.00000000");
        mvc.perform(post("/api/runs?tradeDate=2026-11-12"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("No settlement loaded")));
    }

    @Test
    void simulatorFillsCanBeReconciled() throws Exception {
        String date = "2026-11-13";
        mvc.perform(post("/api/trades/simulate?count=200&tradeDate=" + date))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recorded").value(200));
        generateSettlement(date, "");
        mvc.perform(post("/api/runs?tradeDate=" + date))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.criticalBreaks").value(0))
                .andExpect(jsonPath("$.toleranceBreaks").value(0))
                .andExpect(jsonPath("$.missingBreaks").value(0));
    }

    @Test
    void runsLeftRunningByARestartAreMarkedFailed() {
        runRepository.save(ReconciliationRun.builder()
                .companyId(signedIn(ADMIN).companyId())
                .runId("RUN-interrupted")
                .tradeDate(LocalDate.of(2026, 11, 16))
                .settlementDate(LocalDate.of(2026, 11, 17))
                .status(RunStatus.RUNNING)
                .startedAt(LocalDateTime.now())
                .build());

        runService.failInterruptedRuns();

        ReconciliationRun run = runRepository.findByRunId("RUN-interrupted").orElseThrow();
        assertThat(run.getStatus()).isEqualTo(RunStatus.FAILED);
        assertThat(run.getFailureReason()).startsWith("Interrupted");
    }

    @Test
    void overviewSummarisesATradeDate() throws Exception {
        String date = "2026-11-17";
        mvc.perform(get("/api/overview?tradeDate=" + date))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trades.fills").value(0))
                .andExpect(jsonPath("$.settlement.loaded").value(false))
                .andExpect(jsonPath("$.latestRun").doesNotExist())
                .andExpect(jsonPath("$.openBreaksByCategory", hasSize(5)));

        trade(date, "AAPL", "1.00000000");
        trade(date, "MSFT", "2.00000000");
        generateSettlement(date, "critical=1&phantom=1");
        String runId = runReconciliation(date);

        mvc.perform(get("/api/overview?tradeDate=" + date))
                .andExpect(jsonPath("$.settlementDate").value("2026-11-18"))
                .andExpect(jsonPath("$.trades.fills").value(2))
                .andExpect(jsonPath("$.trades.symbols").value(2))
                .andExpect(jsonPath("$.settlement.loaded").value(true))
                .andExpect(jsonPath("$.settlement.source").value("SIMULATED"))
                .andExpect(jsonPath("$.latestRun.runId").value(runId))
                .andExpect(jsonPath("$.openBreaks").value(2))
                .andExpect(jsonPath("$.openBreaksByCategory[?(@.category=='CRITICAL')].count").value(contains(1)))
                .andExpect(jsonPath("$.openBreaksByCategory[?(@.category=='MISSING_INTERNAL')].count").value(contains(1)));
    }

    @Test
    void settingsExposeCalendarAndThresholds() throws Exception {
        mvc.perform(get("/api/settings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.zone").value("America/New_York"))
                .andExpect(jsonPath("$.holidays", hasItem("2026-12-25")))
                .andExpect(jsonPath("$.holidays", hasItem("2027-03-26")))
                .andExpect(jsonPath("$.settlementHolidays", hasItem("2026-10-12")))
                .andExpect(jsonPath("$.roundingThreshold").value("0.005"))
                .andExpect(jsonPath("$.criticalThreshold").value("0.1"))
                .andExpect(jsonPath("$.autoResolveEnabled").value(true))
                .andExpect(jsonPath("$.ledgerScale").value(8))
                .andExpect(jsonPath("$.settlementScale").value(2))
                .andExpect(jsonPath("$.settlementRounding").value("HALF_UP"))
                .andExpect(jsonPath("$.apiDocsEnabled").value(true));
    }

    @Test
    void unknownApiPathIsAProblemResponseNotTheApp() throws Exception {
        mvc.perform(get("/api/does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

}
