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
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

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

    /** A monitor as it is after a restart: nothing kept in memory. */
    private OperationsMonitor restartedMonitor(AlertNotifier notifier) {
        return new OperationsMonitor(breakRepository, runRepository, companyRepository, calendar, clock,
                properties, List.of(notifier), new SimpleMeterRegistry());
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
