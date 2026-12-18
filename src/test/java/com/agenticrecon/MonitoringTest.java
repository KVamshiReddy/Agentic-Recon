package com.agenticrecon;

import com.agenticrecon.auth.CompanyRepository;
import com.agenticrecon.common.TradingCalendar;
import com.agenticrecon.monitoring.OperationsAlert;
import com.agenticrecon.monitoring.OperationsMonitor;
import com.agenticrecon.reconciliation.ReconciliationRun;
import com.agenticrecon.reconciliation.ReconciliationRunRepository;
import com.agenticrecon.reconciliation.RunStatus;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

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
