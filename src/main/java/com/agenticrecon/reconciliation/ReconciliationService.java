package com.agenticrecon.reconciliation;

import com.agenticrecon.breaks.AutoResolutionResult;
import com.agenticrecon.breaks.BreakDetectionResult;
import com.agenticrecon.breaks.BreakDetectionService;
import com.agenticrecon.breaks.BreakService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Drives one end-to-end reconciliation: open a run, detect breaks, auto-resolve
 * what is safely auto-resolvable, close the run out.
 *
 * Deliberately not @Transactional. The run-row transitions below are each their
 * own transaction, which is what allows a mid-flight failure to still be
 * recorded as FAILED. Wrapping the whole cycle would roll that record back
 * along with everything else.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ReconciliationService {

    private final BreakDetectionService breakDetectionService;
    private final BreakService breakService;
    private final ReconciliationRunService reconciliationRunService;

    public ReconciliationRunResult execute(LocalDate tradeDate) {
        String runId = "RUN-" + UUID.randomUUID();

        log.info("Reconciliation requested: runId={} tradeDate={}", runId, tradeDate);
        reconciliationRunService.startRun(runId, tradeDate);

        try {
            BreakDetectionResult detection = breakDetectionService.detectBreaks(runId, tradeDate);
            AutoResolutionResult resolution = breakService.startAutoResolving(runId);
            ReconciliationRun completed =
                    reconciliationRunService.completeRun(runId, detection, resolution);

            return ReconciliationRunResult.builder()
                    .runId(runId)
                    .tradeDate(tradeDate)
                    .status(completed.getStatus())
                    .symbolsCompared(detection.getSymbolsCompared())
                    .totalBreaks(detection.getTotalBreaks())
                    .roundingBreaks(detection.getRoundingBreaks())
                    .toleranceExceededBreaks(detection.getToleranceExceededBreaks())
                    .criticalBreaks(detection.getCriticalBreaks())
                    .missingBreaks(detection.getMissingBreaks())
                    .autoResolved(resolution.getAutoResolved())
                    .escalated(completed.getEscalated())
                    .durationMs(detection.getDurationMs())
                    .build();

        } catch (RuntimeException e) {
            reconciliationRunService.failRun(runId, e.getMessage());
            throw e;
        }
    }

}
