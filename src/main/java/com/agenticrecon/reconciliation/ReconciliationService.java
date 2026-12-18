package com.agenticrecon.reconciliation;

import com.agenticrecon.breaks.AutoResolutionResult;
import com.agenticrecon.breaks.BreakService;
import com.agenticrecon.common.TradingCalendar;
import com.agenticrecon.common.error.ConflictException;
import com.agenticrecon.monitoring.ReconMetrics;
import com.agenticrecon.profile.ProfileService;
import com.agenticrecon.profile.ReconciliationProfile;
import com.agenticrecon.settlement.SettlementRecordRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Drives one end-to-end reconciliation: open a run, do the work, close the run.
 *
 * Deliberately not @Transactional. The run row's state changes and the
 * reconciliation work are separate transactions, so a failure in the work is
 * rolled back while the run is still recorded as FAILED.
 *
 * Only one run per company and trade date can be in progress at a time. That guard is
 * in-memory, which is correct for this single-instance application; several
 * instances sharing a database would need a database lock instead.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ReconciliationService {

    private final ReconciliationRunService runService;
    private final ReconciliationWorker worker;
    private final BreakService breakService;
    private final SettlementRecordRepository settlementRecordRepository;
    private final TradingCalendar calendar;
    private final ProfileService profileService;
    private final ReconMetrics metrics;

    /** "companyId:tradeDate" of each run in progress. */
    private final Set<String> inProgress = ConcurrentHashMap.newKeySet();

    public ReconciliationRun execute(Long companyId, LocalDate requestedTradeDate) {
        LocalDate tradeDate = calendar.resolveTradeDate(requestedTradeDate);
        LocalDate settlementDate = calendar.settlementDateFor(tradeDate);

        if (!settlementRecordRepository.existsByCompanyIdAndTradeDate(companyId, tradeDate)) {
            throw new ConflictException("No settlement loaded for trade date " + tradeDate
                    + ". Generate or upload settlement first.");
        }
        String lockKey = companyId + ":" + tradeDate;
        if (!inProgress.add(lockKey)) {
            throw new ConflictException("A reconciliation run for " + tradeDate + " is already in progress");
        }

        try {
            // Read once, so the whole run uses one set of settings even if the
            // profile is changed while it is running.
            ReconciliationProfile profile = profileService.current(companyId);
            ReconciliationRun run = runService.start(tradeDate, settlementDate, profile);
            long started = System.nanoTime();
            ReconciliationOutcome outcome;
            ReconciliationRun completed;
            try {
                outcome = worker.reconcile(run.getRunId(), tradeDate, profile);
                completed = runService.complete(run.getRunId(), outcome);
            } catch (RuntimeException e) {
                runService.fail(run.getRunId(), e.getClass().getSimpleName() + ": " + e.getMessage());
                metrics.recordRun(companyId, ReconMetrics.RUN_FAILED, Duration.ofNanos(System.nanoTime() - started));
                throw e;
            }
            metrics.recordRun(companyId, ReconMetrics.RUN_COMPLETED, Duration.ofNanos(System.nanoTime() - started));
            metrics.recordBreaksDetected(companyId, outcome);
            return completed;
        } finally {
            inProgress.remove(lockKey);
        }
    }

    /**
     * Re-runs auto-resolution for a completed run, e.g. after it was disabled
     * during the run. Uses the profile's current rounding threshold.
     */
    public AutoResolutionResult autoResolve(Long companyId, String runId) {
        ReconciliationRun run = runService.get(companyId, runId);
        if (run.getStatus() != RunStatus.COMPLETED) {
            throw new ConflictException("Run " + runId + " is " + run.getStatus()
                    + "; only completed runs can be auto-resolved");
        }
        return breakService.autoResolve(runId, profileService.current(companyId));
    }

}
