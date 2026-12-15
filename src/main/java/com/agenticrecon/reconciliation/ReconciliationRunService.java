package com.agenticrecon.reconciliation;

import com.agenticrecon.common.TradingCalendar;
import com.agenticrecon.common.error.NotFoundException;
import com.agenticrecon.profile.ReconciliationProfile;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Owns the run row and its state changes; nothing else writes to
 * reconciliation_runs.
 *
 * Each change is its own transaction, separate from the reconciliation work,
 * so a run that fails part-way can still be recorded as FAILED. A run stuck at
 * RUNNING forever is worse than one recorded as failed.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ReconciliationRunService {

    private static final int MAX_REASON_LENGTH = 2000;

    private final ReconciliationRunRepository runRepository;
    private final TradingCalendar calendar;

    @Transactional
    public ReconciliationRun start(LocalDate tradeDate, LocalDate settlementDate, ReconciliationProfile profile) {
        ReconciliationRun run = runRepository.save(ReconciliationRun.builder()
                .companyId(profile.getCompanyId())
                .runId("RUN-" + UUID.randomUUID())
                .tradeDate(tradeDate)
                .settlementDate(settlementDate)
                .status(RunStatus.RUNNING)
                .startedAt(calendar.now())
                .profileCode(profile.getCode())
                .ledgerScale(profile.getLedgerScale())
                .settlementScale(profile.getSettlementScale())
                .roundingThreshold(profile.getRoundingThreshold())
                .criticalThreshold(profile.getCriticalThreshold())
                .build());
        log.info("Run started: runId={} tradeDate={}", run.getRunId(), tradeDate);
        return run;
    }

    @Transactional
    public ReconciliationRun complete(String runId, ReconciliationOutcome outcome) {
        ReconciliationRun run = runRepository.findByRunId(runId)
                .orElseThrow(() -> new IllegalStateException("Run " + runId + " disappeared while running"));
        run.setStatus(RunStatus.COMPLETED);
        run.setCompletedAt(calendar.now());
        run.setSymbolsCompared(outcome.symbolsCompared());
        run.setBreaksDetected(outcome.breaksDetected());
        run.setRoundingBreaks(outcome.roundingBreaks());
        run.setToleranceBreaks(outcome.toleranceBreaks());
        run.setCriticalBreaks(outcome.criticalBreaks());
        run.setMissingBreaks(outcome.missingBreaks());
        run.setAutoResolved(outcome.autoResolved());
        run.setSuperseded(outcome.superseded());
        run.setDurationMs(outcome.durationMs());
        log.info("Run completed: runId={} breaks={} autoResolved={} superseded={} duration={}ms",
                runId, outcome.breaksDetected(), outcome.autoResolved(), outcome.superseded(), outcome.durationMs());
        return run;
    }

    @Transactional
    public void fail(String runId, String reason) {
        runRepository.findByRunId(runId).ifPresent(run -> {
            run.setStatus(RunStatus.FAILED);
            run.setCompletedAt(calendar.now());
            run.setFailureReason(truncate(reason));
            log.error("Run failed: runId={} reason={}", runId, reason);
        });
    }

    /**
     * A run left RUNNING at startup was cut off by a shutdown or crash. Its work
     * was rolled back with its transaction, so it is recorded as FAILED.
     */
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void failInterruptedRuns() {
        List<ReconciliationRun> interrupted = runRepository.findByStatus(RunStatus.RUNNING);
        for (ReconciliationRun run : interrupted) {
            run.setStatus(RunStatus.FAILED);
            run.setCompletedAt(calendar.now());
            run.setFailureReason("Interrupted: the application stopped while this run was in progress");
        }
        if (!interrupted.isEmpty()) {
            log.warn("Marked {} interrupted run(s) as FAILED", interrupted.size());
        }
    }

    @Transactional(readOnly = true)
    public ReconciliationRun get(Long companyId, String runId) {
        return runRepository.findByCompanyIdAndRunId(companyId, runId)
                .orElseThrow(() -> new NotFoundException("No run with id " + runId));
    }

    @Transactional(readOnly = true)
    public Page<ReconciliationRun> list(Long companyId, LocalDate tradeDate, Pageable pageable) {
        if (tradeDate == null) {
            return runRepository.findByCompanyId(companyId, pageable);
        }
        return runRepository.findByCompanyIdAndTradeDate(companyId, tradeDate, pageable);
    }

    private static String truncate(String reason) {
        if (reason == null) {
            return "Unknown error";
        }
        return reason.length() <= MAX_REASON_LENGTH ? reason : reason.substring(0, MAX_REASON_LENGTH);
    }

}
