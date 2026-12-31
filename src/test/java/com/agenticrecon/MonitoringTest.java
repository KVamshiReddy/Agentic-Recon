package com.agenticrecon;

import com.agenticrecon.auth.CompanyRepository;
import com.agenticrecon.common.TradingCalendar;
import com.agenticrecon.breaks.BreakRepository;
import com.agenticrecon.monitoring.AlertNotifier;
import com.agenticrecon.monitoring.MonitoringProperties;
import com.agenticrecon.monitoring.OperationsAlert;
import com.agenticrecon.monitoring.OperationsMonitor;
import com.agenticrecon.reconciliation.ReconciliationRun;
import com.agenticrecon.reconciliation.ReconciliationRunRepository;
import com.agenticrecon.reconciliation.RunStatus;
import com.agenticrecon.triage.BreakTriageService;
import com.jayway.jsonpath.JsonPath;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The operations check reports each failed run and each ageing break once, and
 * the run metrics count what happened. Its own database, so the counts are its own.
 */
@SpringBootTest(properties = "test.database=monitoring-test")
@Import(TestcontainersConfiguration.class)
class MonitoringTest extends ApiTestSupport {

    @Autowired
    private OperationsMonitor monitor;
    @Autowired
    private MeterRegistry registry;
    @Autowired
    private ReconciliationRunRepository runRepository;
    @Autowired
    private CompanyRepository companyRepository;
    @Autowired
    private TradingCalendar calendar;
    @Autowired
    private BreakRepository breakRepository;
    @Autowired
    private Clock clock;
    @Autowired
    private MonitoringProperties properties;
    @Autowired
    private BreakTriageService triageService;

    @Test
    void failedRunIsReportedOnce() {
        Long companyId = companyRepository.findByCode(COMPANY).orElseThrow().getId();
        ReconciliationRun run = runRepository.save(ReconciliationRun.builder()
                .companyId(companyId)
                .runId("RUN-monitoring-failed")
                .tradeDate(LocalDate.parse("2026-10-07"))
                .settlementDate(LocalDate.parse("2026-10-08"))
                .status(RunStatus.FAILED)
                .startedAt(calendar.now())
                .completedAt(calendar.now())
                .failureReason("IllegalStateException: simulated outage")
                .build());

        List<OperationsAlert> first = alertsOfKind(monitor.check(), OperationsAlert.Kind.RUN_FAILED);
        assertThat(first).hasSize(1);
        assertThat(first.get(0).companyCode()).isEqualTo(COMPANY);
        assertThat(first.get(0).summary()).contains("2026-10-07");
        assertThat(first.get(0).details().get(0)).contains(run.getRunId()).contains("simulated outage");

        assertThat(alertsOfKind(monitor.check(), OperationsAlert.Kind.RUN_FAILED)).isEmpty();
    }

    @Test
    void ageingBreaksAreReportedOnceAndCounted() throws Exception {
        // Long ago, so well past the ageing limit. A critical break stays open (escalated).
        String date = "2026-10-05";
        trade(date, "MSFT", "1.00000000");
        generateSettlement(date, "critical=1");
        runReconciliation(date);

        List<OperationsAlert> first = alertsOfKind(monitor.check(), OperationsAlert.Kind.BREAKS_AGEING);
        assertThat(first).hasSize(1);
        assertThat(first.get(0).companyCode()).isEqualTo(COMPANY);
        assertThat(first.get(0).details()).anySatisfy(line -> assertThat(line).contains("MSFT").contains(date));

        assertThat(alertsOfKind(monitor.check(), OperationsAlert.Kind.BREAKS_AGEING)).isEmpty();

        assertThat(registry.get("recon.breaks.ageing").tag("company", COMPANY).gauge().value())
                .isGreaterThanOrEqualTo(1);
        assertThat(registry.get("recon.breaks.open").tag("company", COMPANY).tag("category", "CRITICAL")
                .gauge().value()).isGreaterThanOrEqualTo(1);
        assertThat(registry.get("recon.monitor.last_check").gauge().value()).isPositive();
    }

    @Test
    void runsAndBreaksAreCounted() throws Exception {
        Timer completed = registry.find("recon.runs").tag("company", COMPANY).tag("outcome", "completed").timer();
        long runsBefore = completed == null ? 0 : completed.count();

        String date = "2026-10-09";
        trade(date, "NVDA", "1.00000000");
        generateSettlement(date, "critical=1");
        runReconciliation(date);

        assertThat(registry.get("recon.runs").tag("company", COMPANY).tag("outcome", "completed").timer().count())
                .isEqualTo(runsBefore + 1);
        assertThat(registry.get("recon.breaks.detected").tag("company", COMPANY).tag("kind", "critical")
                .counter().count()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void aRestartDoesNotReportTheSameThingsAgain() throws Exception {
        String date = "2026-10-13";
        trade(date, "AMZN", "1.00000000");
        generateSettlement(date, "critical=1");
        runReconciliation(date);
        saveFailedRun("RUN-before-restart", "2026-10-14");
        assertThat(mentions(monitor.check(), date)).isTrue();

        List<OperationsAlert> afterRestart = restartedMonitor(alert -> { }).check();

        assertThat(mentions(afterRestart, date)).isFalse();
        assertThat(mentions(afterRestart, "RUN-before-restart")).isFalse();
    }

    @Test
    void anAlertThatCouldNotBeSentIsTriedAgain() throws Exception {
        String date = "2026-10-15";
        trade(date, "TSLA", "1.00000000");
        generateSettlement(date, "critical=1");
        runReconciliation(date);

        List<OperationsAlert> delivered = new ArrayList<>();
        boolean[] down = {true};
        OperationsMonitor withFlakyNotifier = restartedMonitor(alert -> {
            if (down[0]) {
                throw new IllegalStateException("simulated Slack outage");
            }
            delivered.add(alert);
        });
        saveFailedRun("RUN-during-outage", "2026-10-16");

        withFlakyNotifier.check();
        assertThat(delivered).isEmpty();

        down[0] = false;
        withFlakyNotifier.check();
        assertThat(mentions(delivered, date)).isTrue();
        assertThat(mentions(delivered, "RUN-during-outage")).isTrue();

        delivered.clear();
        withFlakyNotifier.check();
        assertThat(delivered).isEmpty();
    }

    @Test
    void aRerunReportsOnlyBreaksThatChanged() throws Exception {
        String date = "2026-10-19";
        trade(date, "AAPL", "1.00000000");
        generateSettlement(date, "critical=1");
        runReconciliation(date);
        assertThat(mentions(monitor.check(), date)).isTrue();

        runReconciliation(date);
        assertThat(mentions(monitor.check(), date)).isFalse();

        // Another fill changes the difference, so this is news.
        trade(date, "AAPL", "5.00000000");
        runReconciliation(date);
        assertThat(mentions(monitor.check(), date)).isTrue();
    }

    @Test
    void aRunWithSeriousBreaksIsReportedOnce() throws Exception {
        String date = "2026-10-20";
        trade(date, "META", "1.00000000");
        generateSettlement(date, "critical=1");
        String runId = runReconciliation(date);

        List<OperationsAlert> first = alertsForPage(monitor.check(), "/runs/" + runId);
        assertThat(first).hasSize(1);
        assertThat(first.get(0).kind()).isEqualTo(OperationsAlert.Kind.SERIOUS_BREAKS);
        assertThat(first.get(0).companyCode()).isEqualTo(COMPANY);
        assertThat(first.get(0).summary()).contains(date).contains("1 serious break");
        assertThat(first.get(0).details().get(0)).contains("META").contains("CRITICAL");

        assertThat(alertsOfKind(monitor.check(), OperationsAlert.Kind.SERIOUS_BREAKS)).isEmpty();
    }

    @Test
    void aCleanRunIsNotReported() throws Exception {
        String date = "2026-10-21";
        trade(date, "META", "1.00000000");
        generateSettlement(date, "");
        String runId = runReconciliation(date);

        assertThat(alertsForPage(monitor.check(), "/runs/" + runId)).isEmpty();
    }

    @Test
    void aRerunReportsOnlyNewOrChangedSeriousBreaks() throws Exception {
        String date = "2026-10-22";
        trade(date, "META", "1.00000000");
        generateSettlement(date, "critical=1");
        runReconciliation(date);
        monitor.check();

        String unchanged = runReconciliation(date);
        assertThat(alertsForPage(monitor.check(), "/runs/" + unchanged)).isEmpty();

        // Not in the settlement file: a new serious break next to the old one.
        trade(date, "ORCL", "3.00000000");
        String changed = runReconciliation(date);
        List<OperationsAlert> alerts = alertsForPage(monitor.check(), "/runs/" + changed);
        assertThat(alerts).hasSize(1);
        assertThat(alerts.get(0).details()).hasSize(1);
        assertThat(alerts.get(0).details().get(0)).contains("ORCL").contains("MISSING_SETTLEMENT");
    }

    @Test
    void aRerunDoesNotReportABreakAPersonClosed() throws Exception {
        String date = "2026-12-02";
        trade(date, "AMD", "1.00000000");
        generateSettlement(date, "critical=1");
        String runId = runReconciliation(date);
        assertThat(mentions(monitor.check(), date)).isTrue();
        String breakId = JsonPath.read(json(mvc.perform(get("/api/breaks?runId=" + runId))), "$.content[0].breakId");
        mvc.perform(post("/api/breaks/" + breakId + "/close").contentType(MediaType.APPLICATION_JSON)
                .content("{\"note\":\"Explained by the broker\"}")).andExpect(status().isOk());

        runReconciliation(date);

        assertThat(mentions(monitor.check(), date)).isFalse();
    }

    @Test
    void theLargestTenSeriousBreaksAreListed() throws Exception {
        String date = "2026-10-23";
        trade(date, "META", "1.00000000");
        generateSettlement(date, "");
        for (int i = 1; i <= 12; i++) {
            trade(date, "SYM" + (char) ('A' + i), i + ".00000000");
        }
        String runId = runReconciliation(date);

        List<String> details = alertsForPage(monitor.check(), "/runs/" + runId).get(0).details();
        assertThat(details).hasSize(11);
        assertThat(details.get(0)).contains("SYMM");
        assertThat(details.get(9)).contains("SYMD");
        assertThat(details.get(10)).contains("2 more");
    }

    @Test
    void seriousBreaksThatCouldNotBeSentAreTriedAgain() throws Exception {
        String date = "2026-10-26";
        trade(date, "META", "1.00000000");
        generateSettlement(date, "critical=1");
        String page = "/runs/" + runReconciliation(date);

        restartedMonitor(alert -> {
            throw new IllegalStateException("simulated Slack outage");
        }).check();

        assertThat(alertsForPage(monitor.check(), page)).hasSize(1);
    }

    /** A monitor as it is after a restart: nothing kept in memory. */
    private OperationsMonitor restartedMonitor(AlertNotifier notifier) {
        return new OperationsMonitor(breakRepository, runRepository, companyRepository, calendar, clock,
                properties, List.of(notifier), triageService, new SimpleMeterRegistry());
    }

    private void saveFailedRun(String runId, String tradeDate) {
        runRepository.save(ReconciliationRun.builder()
                .companyId(companyRepository.findByCode(COMPANY).orElseThrow().getId())
                .runId(runId)
                .tradeDate(LocalDate.parse(tradeDate))
                .settlementDate(LocalDate.parse(tradeDate).plusDays(1))
                .status(RunStatus.FAILED)
                .startedAt(calendar.now())
                .completedAt(calendar.now())
                .failureReason("simulated")
                .build());
    }

    private static List<OperationsAlert> alertsForPage(List<OperationsAlert> alerts, String page) {
        List<OperationsAlert> matching = new ArrayList<>();
        for (OperationsAlert alert : alerts) {
            if (page.equals(alert.page())) {
                matching.add(alert);
            }
        }
        return matching;
    }

    private static boolean mentions(List<OperationsAlert> alerts, String text) {
        for (OperationsAlert alert : alerts) {
            for (String line : alert.details()) {
                if (line.contains(text)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static List<OperationsAlert> alertsOfKind(List<OperationsAlert> alerts, OperationsAlert.Kind kind) {
        List<OperationsAlert> matching = new ArrayList<>();
        for (OperationsAlert alert : alerts) {
            if (alert.kind() == kind && COMPANY.equals(alert.companyCode())) {
                matching.add(alert);
            }
        }
        return matching;
    }

}
