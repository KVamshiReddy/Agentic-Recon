package com.agenticrecon.monitoring;

import com.agenticrecon.auth.Company;
import com.agenticrecon.auth.CompanyRepository;
import com.agenticrecon.breaks.Break;
import com.agenticrecon.breaks.BreakCategory;
import com.agenticrecon.breaks.BreakRepository;
import com.agenticrecon.breaks.BreakStatus;
import com.agenticrecon.breaks.CompanyCategoryCount;
import com.agenticrecon.common.TradingCalendar;
import com.agenticrecon.reconciliation.ReconciliationRun;
import com.agenticrecon.reconciliation.ReconciliationRunRepository;
import com.agenticrecon.reconciliation.RunStatus;
import com.agenticrecon.triage.BreakTriageService;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.MultiGauge;
import io.micrometer.core.instrument.Tags;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Looks over every company at a regular interval (see {@link MonitoringConfig})
 * and raises an alert for:
 *
 * <ul>
 *   <li>each run that ended FAILED, including runs cut off by a shutdown and
 *       marked FAILED at startup;</li>
 *   <li>each run that found serious breaks ({@link BreakCategory#SERIOUS}): one alert
 *       per run, largest differences first. After a rerun, only new or changed ones.
 *       With AI on, the largest few are triaged first and the alert says what was found;</li>
 *   <li>breaks still open more than {@code app.monitoring.ageing-business-days}
 *       trading days after their trade date. Each break is reported once, when
 *       it starts ageing, not again at every check.</li>
 * </ul>
 *
 * It also keeps these gauges up to date, so a metrics scrape never queries the
 * database:
 *
 * <ul>
 *   <li>{@code recon.breaks.open}: open breaks, tagged {@code company} and {@code category}</li>
 *   <li>{@code recon.breaks.ageing}: open breaks past the ageing limit, tagged {@code company}</li>
 *   <li>{@code recon.monitor.last_check}: when the last check finished, in epoch seconds
 *       (alert if it stops moving)</li>
 * </ul>
 *
 * What has been reported is remembered in the database, on the run or break, so
 * a restart reports nothing twice. It is only marked once every notifier has
 * taken the alert; until then each check tries again. A rerun that finds the
 * same break again keeps its mark (see BreakService).
 */
@Component
@Slf4j
public class OperationsMonitor {

    /** At most this many serious breaks are listed in one alert. The run's page has them all. */
    private static final int MAX_SERIOUS_BREAKS = 10;

    private final BreakRepository breakRepository;
    private final ReconciliationRunRepository runRepository;
    private final CompanyRepository companyRepository;
    private final TradingCalendar calendar;
    private final Clock clock;
    private final MonitoringProperties properties;
    private final List<AlertNotifier> notifiers;
    private final BreakTriageService triageService;

    /** Runs whose alert is still waiting to be sent: the AI isn't asked again at every try. */
    private final Set<String> triagedRuns = new HashSet<>();

    private final MultiGauge openBreaks;
    private final MultiGauge ageingBreaks;
    private final AtomicLong lastCheckEpochSeconds = new AtomicLong();

    public OperationsMonitor(BreakRepository breakRepository, ReconciliationRunRepository runRepository,
                             CompanyRepository companyRepository, TradingCalendar calendar, Clock clock,
                             MonitoringProperties properties, List<AlertNotifier> notifiers,
                             BreakTriageService triageService, MeterRegistry registry) {
        this.breakRepository = breakRepository;
        this.runRepository = runRepository;
        this.companyRepository = companyRepository;
        this.calendar = calendar;
        this.clock = clock;
        this.properties = properties;
        this.notifiers = notifiers;
        this.triageService = triageService;

        this.openBreaks = MultiGauge.builder("recon.breaks.open")
                .description("Open breaks (detected, under review or escalated)")
                .register(registry);
        this.ageingBreaks = MultiGauge.builder("recon.breaks.ageing")
                .description("Open breaks past the ageing limit")
                .register(registry);
        Gauge.builder("recon.monitor.last_check", lastCheckEpochSeconds, AtomicLong::get)
                .description("When the operations check last finished, in epoch seconds")
                .register(registry);
    }

    /**
     * One check: refresh the gauges, then report new failed runs, new
     * serious breaks and newly ageing breaks to every {@link AlertNotifier}.
     *
     * @return the alerts raised, including any that could not be delivered
     */
    public synchronized List<OperationsAlert> check() {
        List<Company> companies = companyRepository.findAll();
        Map<Long, String> codes = new LinkedHashMap<>();
        for (Company company : companies) {
            codes.put(company.getId(), company.getCode());
        }

        refreshOpenBreaks(codes);
        List<Break> ageing = breakRepository.findByStatusInAndTradeDateBeforeOrderByCompanyIdAscTradeDateAscIdAsc(
                BreakStatus.OPEN, ageingCutoff());
        refreshAgeingBreaks(codes, ageing);

        List<OperationsAlert> alerts = new ArrayList<>();
        alerts.addAll(reportFailedRuns(codes));
        alerts.addAll(reportSeriousBreaks(codes));
        alerts.addAll(reportAgeingBreaks(codes, ageing));
        lastCheckEpochSeconds.set(clock.instant().getEpochSecond());
        return alerts;
    }

    /** A break whose trade date is before this date is ageing. */
    LocalDate ageingCutoff() {
        LocalDate cutoff = calendar.currentTradeDate();
        for (int i = 0; i < properties.ageingBusinessDays(); i++) {
            cutoff = calendar.previousTradingDay(cutoff);
        }
        return cutoff;
    }

    private void refreshOpenBreaks(Map<Long, String> codes) {
        // Every company and category gets a row, so a count that drops to zero shows as 0.
        Map<String, Long> counts = new LinkedHashMap<>();
        for (CompanyCategoryCount row : breakRepository.countByCompanyAndCategory(BreakStatus.OPEN)) {
            counts.put(row.companyId() + ":" + row.category(), row.count());
        }
        List<MultiGauge.Row<?>> rows = new ArrayList<>();
        for (Map.Entry<Long, String> company : codes.entrySet()) {
            for (BreakCategory category : BreakCategory.values()) {
                Long count = counts.get(company.getKey() + ":" + category);
                if (count == null) {
                    count = 0L;
                }
                rows.add(MultiGauge.Row.of(Tags.of("company", company.getValue(), "category", category.name()),
                        count));
            }
        }
        openBreaks.register(rows, true);
    }

    private void refreshAgeingBreaks(Map<Long, String> codes, List<Break> ageing) {
        Map<Long, Long> counts = new LinkedHashMap<>();
        for (Long companyId : codes.keySet()) {
            counts.put(companyId, 0L);
        }
        for (Break b : ageing) {
            Long current = counts.get(b.getCompanyId());
            if (current == null) {
                current = 0L;
            }
            counts.put(b.getCompanyId(), current + 1);
        }
        List<MultiGauge.Row<?>> rows = new ArrayList<>();
        for (Map.Entry<Long, Long> entry : counts.entrySet()) {
            rows.add(MultiGauge.Row.of(Tags.of("company", codeOf(codes, entry.getKey())), entry.getValue()));
        }
        ageingBreaks.register(rows, true);
    }

    private List<OperationsAlert> reportFailedRuns(Map<Long, String> codes) {
        List<ReconciliationRun> failed = runRepository
                .findByStatusAndFailureReportedAtIsNullOrderByIdAsc(RunStatus.FAILED);
        List<OperationsAlert> alerts = new ArrayList<>();
        for (ReconciliationRun run : failed) {
            String summary = "Reconciliation run for trade date " + run.getTradeDate()
                    + " failed. Its breaks are unknown until it is run again.";
            List<String> details = new ArrayList<>();
            details.add("run " + run.getRunId() + ": " + run.getFailureReason());
            OperationsAlert alert = new OperationsAlert(OperationsAlert.Kind.RUN_FAILED,
                    codeOf(codes, run.getCompanyId()), summary, details, "/runs/" + run.getRunId());
            alerts.add(alert);
            if (notifyAll(alert)) {
                runRepository.markFailureReported(run.getId(), calendar.now());
            }
        }
        return alerts;
    }

    private List<OperationsAlert> reportSeriousBreaks(Map<Long, String> codes) {
        Map<String, List<Break>> byRun = new LinkedHashMap<>();
        for (Break b : breakRepository.findByStatusInAndCategoryInAndSeriousReportedAtIsNullOrderByIdAsc(
                BreakStatus.OPEN, BreakCategory.SERIOUS)) {
            List<Break> list = byRun.get(b.getRunId());
            if (list == null) {
                list = new ArrayList<>();
                byRun.put(b.getRunId(), list);
            }
            list.add(b);
        }

        List<OperationsAlert> alerts = new ArrayList<>();
        for (Map.Entry<String, List<Break>> entry : byRun.entrySet()) {
            List<Break> serious = entry.getValue();
            serious.sort(Comparator.comparing((Break b) -> b.getDifference().abs()).reversed());

            if (triagedRuns.add(entry.getKey())) {
                triageService.triageAutomatically(serious);
            }

            Break first = serious.get(0);
            String summary = serious.size() + " serious break(s) to look at for trade date "
                    + first.getTradeDate() + ".";
            List<String> details = new ArrayList<>();
            List<Long> reported = new ArrayList<>();
            for (Break b : serious) {
                reported.add(b.getId());
                if (details.size() < MAX_SERIOUS_BREAKS) {
                    String line = b.getSymbol() + " " + b.getCategory() + ", difference " + plain(b.getDifference())
                            + " (ledger " + plain(b.getInternalPosition())
                            + ", settlement " + plain(b.getSettlementPosition()) + ")";
                    String likelyCause = triageService.likelyCause(b);
                    if (likelyCause != null) {
                        line += "\n    AI suggestion: " + likelyCause;
                    }
                    details.add(line);
                }
            }
            if (serious.size() > MAX_SERIOUS_BREAKS) {
                details.add("... and " + (serious.size() - MAX_SERIOUS_BREAKS) + " more");
            }

            OperationsAlert alert = new OperationsAlert(OperationsAlert.Kind.SERIOUS_BREAKS,
                    codeOf(codes, first.getCompanyId()), summary, details, "/runs/" + entry.getKey());
            alerts.add(alert);
            if (notifyAll(alert)) {
                breakRepository.markSeriousReported(reported, calendar.now());
                triagedRuns.remove(entry.getKey());
            }
        }
        return alerts;
    }

    /** Without trailing zeros; "absent" when that side has no position. */
    private static String plain(BigDecimal shares) {
        if (shares == null) {
            return "absent";
        }
        return shares.stripTrailingZeros().toPlainString();
    }

    private List<OperationsAlert> reportAgeingBreaks(Map<Long, String> codes, List<Break> ageing) {
        // Newly ageing breaks, grouped by company (the list is sorted by company).
        Map<Long, List<Break>> newByCompany = new LinkedHashMap<>();
        Map<Long, Integer> totalByCompany = new LinkedHashMap<>();
        for (Break b : ageing) {
            Integer total = totalByCompany.get(b.getCompanyId());
            totalByCompany.put(b.getCompanyId(), total == null ? 1 : total + 1);
            if (b.getAgeingReportedAt() != null) {
                continue;
            }
            List<Break> list = newByCompany.get(b.getCompanyId());
            if (list == null) {
                list = new ArrayList<>();
                newByCompany.put(b.getCompanyId(), list);
            }
            list.add(b);
        }

        List<OperationsAlert> alerts = new ArrayList<>();
        for (Map.Entry<Long, List<Break>> entry : newByCompany.entrySet()) {
            List<Break> fresh = entry.getValue();
            int total = totalByCompany.get(entry.getKey());
            String summary = fresh.size() + " break(s) still open more than " + properties.ageingBusinessDays()
                    + " trading days after their trade date (" + total + " ageing in all).";
            List<String> details = new ArrayList<>();
            for (Break b : fresh) {
                if (details.size() == properties.maxDetailLines()) {
                    details.add("... and " + (fresh.size() - properties.maxDetailLines()) + " more");
                    break;
                }
                details.add(b.getBreakId() + " " + b.getSymbol() + " " + b.getCategory() + " " + b.getStatus()
                        + ", trade date " + b.getTradeDate());
            }
            OperationsAlert alert = new OperationsAlert(OperationsAlert.Kind.BREAKS_AGEING,
                    codeOf(codes, entry.getKey()), summary, details, null);
            alerts.add(alert);
            if (notifyAll(alert)) {
                List<Long> reported = new ArrayList<>();
                for (Break b : fresh) {
                    reported.add(b.getId());
                }
                breakRepository.markAgeingReported(reported, calendar.now());
            }
        }
        return alerts;
    }

    /** @return true when every notifier took the alert */
    private boolean notifyAll(OperationsAlert alert) {
        boolean delivered = true;
        for (AlertNotifier notifier : notifiers) {
            try {
                notifier.send(alert);
            } catch (RuntimeException e) {
                delivered = false;
                log.error("Alert notifier {} failed, trying again at the next check: {}",
                        notifier.getClass().getSimpleName(), e.toString());
            }
        }
        return delivered;
    }

    private static String codeOf(Map<Long, String> codes, Long companyId) {
        String code = codes.get(companyId);
        if (code == null) {
            return String.valueOf(companyId);
        }
        return code;
    }

}
