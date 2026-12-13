package com.agenticrecon.reconciliation;

import com.agenticrecon.breaks.AutoResolutionResult;
import com.agenticrecon.breaks.BreakDetectionResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Owns the run row and its state transitions. Nothing else writes to
 * reconciliation_runs.
 *
 * Each transition is its own transaction so that a run which fails mid-flight
 * can still be marked FAILED - a run stuck at RUNNING forever is worse than one
 * recorded as failed.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ReconciliationRunService {

    public static final String STATUS_RUNNING = "RUNNING";
    public static final String STATUS_COMPLETED = "COMPLETED";
    public static final String STATUS_FAILED = "FAILED";

    private final ReconciliationRunRepository reconciliationRunRepository;

    @Transactional
    public ReconciliationRun startRun(String runId, LocalDate runDate) {
        if (reconciliationRunRepository.existsByRunDateAndStatus(runDate, STATUS_COMPLETED)) {
            log.warn("A completed run already exists for {} - starting another", runDate);
        }

        ReconciliationRun run = ReconciliationRun.builder()
                .runId(runId)
                .runDate(runDate)
                .status(STATUS_RUNNING)
                .startedAt(LocalDateTime.now())
                .build();

        reconciliationRunRepository.save(run);
        log.info("Run started: runId={} date={}", runId, runDate);

        return run;
    }

    @Transactional
    public ReconciliationRun completeRun(String runId,
                                         BreakDetectionResult detection,
                                         AutoResolutionResult resolution) {

        ReconciliationRun run = reconciliationRunRepository.findByRunId(runId)
                .orElseThrow(() -> new IllegalStateException("Run not found: " + runId));

        int escalated = detection.getCriticalBreaks() + detection.getMissingBreaks();

        run.setStatus(STATUS_COMPLETED);
        run.setCompletedAt(LocalDateTime.now());
        run.setTotalSymbols(detection.getSymbolsCompared());
        run.setSymbolsProcessed(detection.getSymbolsCompared());
        run.setBreaksDetected(detection.getTotalBreaks());
        run.setAutoResolved(resolution.getAutoResolved());
        run.setEscalated(escalated);
        run.setDurationMs(detection.getDurationMs());

        reconciliationRunRepository.save(run);

        log.info("Run completed: runId={} breaks={} autoResolved={} escalated={} duration={}ms",
                runId, detection.getTotalBreaks(), resolution.getAutoResolved(),
                escalated, detection.getDurationMs());

        return run;
    }

    @Transactional
    public void failRun(String runId, String reason) {
        reconciliationRunRepository.findByRunId(runId).ifPresent(run -> {
            run.setStatus(STATUS_FAILED);
            run.setCompletedAt(LocalDateTime.now());
            reconciliationRunRepository.save(run);
            log.error("Run failed: runId={} reason={}", runId, reason);
        });
    }

    public List<ReconciliationRun> getRunsByDate(LocalDate date) {
        return reconciliationRunRepository.findByRunDate(date);
    }

    public Optional<ReconciliationRun> getRun(String runId) {
        return reconciliationRunRepository.findByRunId(runId);
    }

}
