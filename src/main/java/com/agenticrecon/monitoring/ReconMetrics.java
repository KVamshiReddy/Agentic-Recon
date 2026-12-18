package com.agenticrecon.monitoring;

import com.agenticrecon.auth.Company;
import com.agenticrecon.auth.CompanyRepository;
import com.agenticrecon.reconciliation.ReconciliationOutcome;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The app's own metrics, counted as things happen. Served with the standard
 * JVM, HTTP and database metrics at {@code /actuator/prometheus} on the
 * management port.
 *
 * <ul>
 *   <li>{@code recon.runs} (timer): each run, tagged {@code company} and
 *       {@code outcome} = completed | failed</li>
 *   <li>{@code recon.breaks.detected} (counter): breaks found by completed runs,
 *       tagged {@code company} and {@code kind} = rounding | tolerance | critical | missing</li>
 *   <li>{@code recon.breaks.auto_resolved} (counter): ROUNDING breaks the engine closed</li>
 *   <li>{@code recon.triage} (timer): each AI triage of one break, tagged {@code company}
 *       and {@code outcome} = noted | escalated | failed</li>
 * </ul>
 *
 * Gauges of what is open right now are kept by {@link OperationsMonitor}.
 * Companies are tagged by their code, never their name.
 */
@Component
public class ReconMetrics {

    public static final String RUN_COMPLETED = "completed";
    public static final String RUN_FAILED = "failed";

    public static final String TRIAGE_NOTED = "noted";
    public static final String TRIAGE_ESCALATED = "escalated";
    public static final String TRIAGE_FAILED = "failed";

    private final MeterRegistry registry;
    private final CompanyRepository companyRepository;

    /** Company codes never change, so each is looked up once. */
    private final Map<Long, String> companyCodes = new ConcurrentHashMap<>();

    public ReconMetrics(MeterRegistry registry, CompanyRepository companyRepository) {
        this.registry = registry;
        this.companyRepository = companyRepository;
    }

    public void recordRun(Long companyId, String outcome, Duration took) {
        Timer.builder("recon.runs")
                .description("Reconciliation runs")
                .tag("company", companyCode(companyId))
                .tag("outcome", outcome)
                .register(registry)
                .record(took);
    }

    public void recordBreaksDetected(Long companyId, ReconciliationOutcome outcome) {
        String company = companyCode(companyId);
        countBreaks(company, "rounding", outcome.roundingBreaks());
        countBreaks(company, "tolerance", outcome.toleranceBreaks());
        countBreaks(company, "critical", outcome.criticalBreaks());
        countBreaks(company, "missing", outcome.missingBreaks());
        Counter.builder("recon.breaks.auto_resolved")
                .description("ROUNDING breaks resolved by the engine")
                .tag("company", company)
                .register(registry)
                .increment(outcome.autoResolved());
    }

    public void recordTriage(Long companyId, String outcome, Duration took) {
        Timer.builder("recon.triage")
                .description("AI triage of one break")
                .tag("company", companyCode(companyId))
                .tag("outcome", outcome)
                .register(registry)
                .record(took);
    }

    /** The company's code, or its id when the company cannot be found. */
    public String companyCode(Long companyId) {
        String cached = companyCodes.get(companyId);
        if (cached != null) {
            return cached;
        }
        Optional<Company> company;
        try {
            company = companyRepository.findById(companyId);
        } catch (RuntimeException e) {
            // A metric must never be the reason a run or a triage fails.
            return String.valueOf(companyId);
        }
        if (company.isEmpty()) {
            return String.valueOf(companyId);
        }
        String code = company.get().getCode();
        companyCodes.put(companyId, code);
        return code;
    }

    private void countBreaks(String company, String kind, int count) {
        Counter.builder("recon.breaks.detected")
                .description("Breaks found by completed runs")
                .tag("company", company)
                .tag("kind", kind)
                .register(registry)
                .increment(count);
    }

}
