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
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.MultiGauge;
import io.micrometer.core.instrument.Tags;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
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
 *   <li>each run that ended FAILED since the last check, including runs cut off
 *       by a shutdown and marked FAILED at startup;</li>
 *   <li>breaks still open more than {@code app.monitoring.ageing-business-days}
 *       business days after their trade date. Each break is reported once, when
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
 * What has been reported is remembered in memory, so after a restart each
 * ageing break is reported once more.
 */
@Component
@Slf4j
public class OperationsMonitor {

    private final BreakRepository breakRepository;
    private final ReconciliationRunRepository runRepository;
    private final CompanyRepository companyRepository;
    private final TradingCalendar calendar;
    private final Clock clock;
    private final MonitoringProperties properties;
    private final List<AlertNotifier> notifiers;

    private final MultiGauge openBreaks;
    private final MultiGauge ageingBreaks;
    private final AtomicLong lastCheckEpochSeconds = new AtomicLong();

    /** Failed runs completed after this were not reported yet. */
    private LocalDateTime reportedRunsUpTo;
    /** Ageing breaks already reported, by database id. */
    private final Set<Long> reportedAgeingBreaks = new HashSet<>();

    public OperationsMonitor(BreakRepository breakRepository, ReconciliationRunRepository runRepository,
                             CompanyRepository companyRepository, TradingCalendar calendar, Clock clock,
                             MonitoringProperties properties, List<AlertNotifier> notifiers,
                             MeterRegistry registry) {
        this.breakRepository = breakRepository;
        this.runRepository = runRepository;
        this.companyRepository = companyRepository;
        this.calendar = calendar;
        this.clock = clock;
        this.properties = properties;
        this.notifiers = notifiers;
        this.reportedRunsUpTo = calendar.now();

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
     * One check: refresh the gauges, then report new failed runs and newly
     * ageing breaks to every {@link AlertNotifier}.
     *
     * @return the alerts sent
     */
    public synchronized List<OperationsAlert> check() {
        LocalDateTime checkTime = calendar.now();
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
        alerts.addAll(failedRunAlerts(codes, checkTime));
        alerts.addAll(ageingBreakAlerts(codes, ageing));

        for (OperationsAlert alert : alerts) {
            notifyAll(alert);
        }
        reportedRunsUpTo = checkTime;
        lastCheckEpochSeconds.set(clock.instant().getEpochSecond());
        return alerts;
    }

    /** A break whose trade date is before this date is ageing. */
    LocalDate ageingCutoff() {
        LocalDate cutoff = calendar.currentTradeDate();
        for (int i = 0; i < properties.ageingBusinessDays(); i++) {
            cutoff = calendar.previousBusinessDay(cutoff);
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

    private List<OperationsAlert> failedRunAlerts(Map<Long, String> codes, LocalDateTime checkTime) {
        List<ReconciliationRun> failed = runRepository
                .findByStatusAndCompletedAtGreaterThanAndCompletedAtLessThanEqualOrderByIdAsc(
                        RunStatus.FAILED, reportedRunsUpTo, checkTime);
        List<OperationsAlert> alerts = new ArrayList<>();
        for (ReconciliationRun run : failed) {
            String summary = "Reconciliation run for trade date " + run.getTradeDate()
                    + " failed. Its breaks are unknown until it is run again.";
            List<String> details = new ArrayList<>();
            details.add("run " + run.getRunId() + ": " + run.getFailureReason());
            alerts.add(new OperationsAlert(OperationsAlert.Kind.RUN_FAILED, codeOf(codes, run.getCompanyId()),
                    summary, details));
        }
        return alerts;
    }

    private List<OperationsAlert> ageingBreakAlerts(Map<Long, String> codes, List<Break> ageing) {
        // Newly ageing breaks, grouped by company (the list is sorted by company).
        Map<Long, List<Break>> newByCompany = new LinkedHashMap<>();
        Map<Long, Integer> totalByCompany = new LinkedHashMap<>();
        Set<Long> stillAgeing = new HashSet<>();
        for (Break b : ageing) {
            stillAgeing.add(b.getId());
            Integer total = totalByCompany.get(b.getCompanyId());
            totalByCompany.put(b.getCompanyId(), total == null ? 1 : total + 1);
            if (reportedAgeingBreaks.contains(b.getId())) {
                continue;
            }
            List<Break> list = newByCompany.get(b.getCompanyId());
            if (list == null) {
                list = new ArrayList<>();
                newByCompany.put(b.getCompanyId(), list);
            }
            list.add(b);
        }
        // Forget breaks that were closed meanwhile, so the set doesn't grow forever.
        reportedAgeingBreaks.retainAll(stillAgeing);

        List<OperationsAlert> alerts = new ArrayList<>();
        for (Map.Entry<Long, List<Break>> entry : newByCompany.entrySet()) {
            List<Break> fresh = entry.getValue();
            int total = totalByCompany.get(entry.getKey());
            String summary = fresh.size() + " break(s) still open more than " + properties.ageingBusinessDays()
                    + " business days after their trade date (" + total + " ageing in all).";
            List<String> details = new ArrayList<>();
            for (Break b : fresh) {
                if (details.size() == properties.maxDetailLines()) {
                    details.add("... and " + (fresh.size() - properties.maxDetailLines()) + " more");
                    break;
                }
                details.add(b.getBreakId() + " " + b.getSymbol() + " " + b.getCategory() + " " + b.getStatus()
                        + ", trade date " + b.getTradeDate());
            }
            alerts.add(new OperationsAlert(OperationsAlert.Kind.BREAKS_AGEING, codeOf(codes, entry.getKey()),
                    summary, details));
            for (Break b : fresh) {
                reportedAgeingBreaks.add(b.getId());
            }
        }
        return alerts;
    }

    private void notifyAll(OperationsAlert alert) {
        for (AlertNotifier notifier : notifiers) {
            try {
                notifier.send(alert);
            } catch (RuntimeException e) {
                log.error("Alert notifier {} failed: {}", notifier.getClass().getSimpleName(), e.toString());
            }
        }
    }

    private static String codeOf(Map<Long, String> codes, Long companyId) {
        String code = codes.get(companyId);
        if (code == null) {
            return String.valueOf(companyId);
        }
        return code;
    }

}
