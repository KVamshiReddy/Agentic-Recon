package com.agenticrecon;

import com.agenticrecon.auth.Role;
import com.agenticrecon.breaks.Break;
import com.agenticrecon.profile.ReconciliationProfile;
import com.agenticrecon.triage.BreakTriager;
import com.agenticrecon.triage.TriageFinding;
import com.agenticrecon.triage.TriageFinding.Cause;
import com.agenticrecon.triage.TriageFinding.Confidence;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * AI break triage through the HTTP API, against a real PostgreSQL, with a fake
 * AI: what gets recorded, who may start it, and the limits.
 *
 * Detection already puts TOLERANCE_EXCEEDED breaks UNDER_REVIEW and CRITICAL
 * and missing breaks ESCALATED, so an escalation by the triage shows on a
 * tolerance break.
 */
@SpringBootTest(properties = {"test.database=triage-test", "app.triage.max-breaks-per-request=2"})
@Import({TestcontainersConfiguration.class, BreakTriageApiTest.FakeAi.class})
class BreakTriageApiTest extends ApiTestSupport {

    static volatile boolean aiOn = true;
    static volatile boolean recommendEscalation = true;
    static final AtomicInteger calls = new AtomicInteger();

    @TestConfiguration
    static class FakeAi {

        @Bean
        @Primary
        BreakTriager fakeBreakTriager() {
            return new BreakTriager() {
                @Override
                public boolean enabled() {
                    return aiOn;
                }

                @Override
                public TriageFinding investigate(Break b, ReconciliationProfile profile) {
                    calls.incrementAndGet();
                    return new TriageFinding(Cause.UNKNOWN, "Fake cause for " + b.getSymbol(), "fake evidence",
                            "Check the fills.", recommendEscalation, Confidence.MEDIUM);
                }
            };
        }

    }

    @BeforeEach
    void resetFakeAi() {
        aiOn = true;
        recommendEscalation = true;
    }

    @Test
    void recordsANoteAndEscalatesWhenRecommended() throws Exception {
        String date = "2026-11-16";
        String breakId = breakFor(date, "tolerance=1", "TOLERANCE_EXCEEDED");

        mvc.perform(post("/api/breaks/" + breakId + "/triage"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.likelyCause").value(containsString("Fake cause")))
                .andExpect(jsonPath("$.confidence").value("MEDIUM"))
                .andExpect(jsonPath("$.escalationRecommended").value(true))
                .andExpect(jsonPath("$.escalated").value(true))
                .andExpect(jsonPath("$.status").value("ESCALATED"));

        String audit = json(mvc.perform(get("/api/breaks/" + breakId + "/audit")));
        List<String> noteDetails = JsonPath.read(audit, "$[?(@.action == 'NOTE')].detail");
        List<String> noteActors = JsonPath.read(audit, "$[?(@.action == 'NOTE')].actor");
        List<String> escalationActors = JsonPath.read(audit, "$[?(@.action == 'ESCALATED')].actor");
        assertThat(noteDetails).hasSize(1);
        assertThat(noteDetails.get(0)).contains("asked for by alice", "Likely cause: Fake cause",
                "Next step: Check the fills.", "check it before acting on it");
        assertThat(noteActors).containsExactly("agent:triage");
        assertThat(escalationActors).containsExactly("agent:triage");
    }

    @Test
    void leavesTheStatusAloneWhenEscalationIsNotRecommended() throws Exception {
        recommendEscalation = false;
        String breakId = breakFor("2026-11-17", "tolerance=1", "TOLERANCE_EXCEEDED");

        mvc.perform(post("/api/breaks/" + breakId + "/triage"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.escalated").value(false))
                .andExpect(jsonPath("$.status").value("UNDER_REVIEW"));
    }

    @Test
    void anAlreadyEscalatedBreakOnlyGetsANote() throws Exception {
        String breakId = breakFor("2026-11-18", "critical=1", "CRITICAL");

        mvc.perform(post("/api/breaks/" + breakId + "/triage"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.escalationRecommended").value(true))
                .andExpect(jsonPath("$.escalated").value(false))
                .andExpect(jsonPath("$.status").value("ESCALATED"));
    }

    @Test
    void aClosedBreakIsRefusedWithoutAskingTheAi() throws Exception {
        String breakId = breakFor("2026-11-19", "tolerance=1", "TOLERANCE_EXCEEDED");
        mvc.perform(post("/api/breaks/" + breakId + "/close").contentType(MediaType.APPLICATION_JSON)
                .content("{\"note\":\"explained\"}")).andExpect(status().isOk());
        int before = calls.get();

        mvc.perform(post("/api/breaks/" + breakId + "/triage"))
                .andExpect(status().isConflict());
        assertThat(calls.get()).isEqualTo(before);
    }

    @Test
    void apiKeysCannotStartATriage() throws Exception {
        String breakId = breakFor("2026-11-20", "tolerance=1", "TOLERANCE_EXCEEDED");
        int before = calls.get();

        // AGENT keys may not POST here at all; OPERATOR keys reach it and are turned away.
        anonymous.perform(post("/api/breaks/" + breakId + "/triage").header("Authorization", bearer("AGENT")))
                .andExpect(status().isForbidden());
        anonymous.perform(post("/api/breaks/" + breakId + "/triage").header("Authorization", bearer("OPERATOR")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value(containsString("people only")));
        anonymous.perform(post("/api/breaks/triage?tradeDate=2026-11-20").header("Authorization", bearer("OPERATOR")))
                .andExpect(status().isForbidden());
        assertThat(calls.get()).isEqualTo(before);
    }

    @Test
    void withAiOffNothingIsRecorded() throws Exception {
        String breakId = breakFor("2026-11-23", "tolerance=1", "TOLERANCE_EXCEEDED");
        aiOn = false;

        mvc.perform(get("/api/settings")).andExpect(jsonPath("$.aiEnabled").value(false));
        mvc.perform(post("/api/breaks/" + breakId + "/triage"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value(containsString("switched off")));

        String audit = json(mvc.perform(get("/api/breaks/" + breakId + "/audit")));
        List<String> notes = JsonPath.read(audit, "$[?(@.action == 'NOTE')].detail");
        assertThat(notes).isEmpty();
    }

    @Test
    void aWholeDateIsTriagedInBatchesAndNeverTwice() throws Exception {
        String date = "2026-11-24";
        tradeSymbols(date);
        generateSettlement(date, "missing=1&phantom=1&tolerance=1&critical=1");
        runReconciliation(date);

        // Limit is 2 per request (see the test properties): 4 breaks need triage.
        mvc.perform(post("/api/breaks/triage?tradeDate=" + date))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.triaged.length()").value(2))
                .andExpect(jsonPath("$.failed.length()").value(0))
                .andExpect(jsonPath("$.leftForLater").value(2));

        mvc.perform(post("/api/breaks/triage?tradeDate=" + date))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.triaged.length()").value(2))
                .andExpect(jsonPath("$.skippedAlreadyTriaged").value(2))
                .andExpect(jsonPath("$.leftForLater").value(0));

        mvc.perform(post("/api/breaks/triage?tradeDate=" + date))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.triaged.length()").value(0))
                .andExpect(jsonPath("$.skippedAlreadyTriaged").value(4));
    }

    @Test
    void aRerunKeepsTheTriageOfAnUnchangedBreak() throws Exception {
        String date = "2026-11-25";
        String breakId = breakFor(date, "tolerance=1", "TOLERANCE_EXCEEDED");
        mvc.perform(post("/api/breaks/" + breakId + "/triage")).andExpect(status().isOk());
        int before = calls.get();

        // Twice, so the note is also carried on from a break that got it from an earlier one.
        runReconciliation(date);
        runReconciliation(date);

        String page = json(mvc.perform(get("/api/breaks?open=true&tradeDate=" + date
                + "&category=TOLERANCE_EXCEEDED")));
        String newBreakId = JsonPath.read(page, "$.content[0].breakId");
        String newStatus = JsonPath.read(page, "$.content[0].status");
        assertThat(newBreakId).isNotEqualTo(breakId);
        assertThat(newStatus).isEqualTo("ESCALATED");

        String audit = json(mvc.perform(get("/api/breaks/" + newBreakId + "/audit")));
        List<String> notes = JsonPath.read(audit, "$[?(@.action == 'NOTE')].detail");
        assertThat(notes).hasSize(1);
        assertThat(notes.get(0)).startsWith("Carried over from " + breakId).contains("Fake cause")
                .containsOnlyOnce("Carried over");

        mvc.perform(post("/api/breaks/triage?tradeDate=" + date))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.triaged.length()").value(0))
                .andExpect(jsonPath("$.skippedAlreadyTriaged").value(1));
        assertThat(calls.get()).isEqualTo(before);
    }

    @Test
    void aRerunDropsTheTriageOfABreakThatChanged() throws Exception {
        String date = "2026-11-27";
        String breakId = breakFor(date, "critical=1", "CRITICAL");
        mvc.perform(post("/api/breaks/" + breakId + "/triage")).andExpect(status().isOk());
        String symbol = JsonPath.read(json(mvc.perform(get("/api/breaks/" + breakId))), "$.symbol");

        trade(date, symbol, "7.00000000");
        runReconciliation(date);

        mvc.perform(post("/api/breaks/triage?tradeDate=" + date))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.triaged.length()").value(1))
                .andExpect(jsonPath("$.skippedAlreadyTriaged").value(0));
    }

    @Test
    void settingsSayTheAiIsOn() throws Exception {
        mvc.perform(get("/api/settings")).andExpect(jsonPath("$.aiEnabled").value(true));
    }

    // --- helpers ---

    private void tradeSymbols(String date) throws Exception {
        trade(date, "AAPL", "1.00000000");
        trade(date, "AMZN", "2.00000000");
        trade(date, "MSFT", "3.00000000");
        trade(date, "NVDA", "4.00000000");
        trade(date, "TSLA", "5.00000000");
    }

    /** Trades, a settlement with the given faults, a run, and the id of the first break of this kind. */
    private String breakFor(String date, String faults, String category) throws Exception {
        tradeSymbols(date);
        generateSettlement(date, faults);
        runReconciliation(date);
        String page = json(mvc.perform(get("/api/breaks?tradeDate=" + date + "&category=" + category)));
        return JsonPath.read(page, "$.content[0].breakId");
    }

    private String bearer(String role) throws Exception {
        String created = json(mvc.perform(post("/api/admin/api-keys").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"triage-test-" + role.toLowerCase() + "-" + System.nanoTime()
                        + "\",\"role\":\"" + Role.valueOf(role).name() + "\"}")));
        return "Bearer " + JsonPath.read(created, "$.key");
    }

}
