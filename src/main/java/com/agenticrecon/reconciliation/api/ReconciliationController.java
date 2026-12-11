package com.agenticrecon.reconciliation.api;

import com.agenticrecon.audit.AuditLog;
import com.agenticrecon.breaks.AutoResolutionResult;
import com.agenticrecon.breaks.Break;
import com.agenticrecon.breaks.BreakRepository;
import com.agenticrecon.breaks.BreakService;
import com.agenticrecon.constants.Constants;
import com.agenticrecon.reconciliation.ReconciliationRun;
import com.agenticrecon.reconciliation.ReconciliationRunResult;
import com.agenticrecon.reconciliation.ReconciliationRunService;
import com.agenticrecon.reconciliation.ReconciliationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/reconciliation")
@RequiredArgsConstructor
@Slf4j
public class ReconciliationController {

    private final ReconciliationService reconciliationService;
    private final ReconciliationRunService reconciliationRunService;
    private final BreakService breakService;
    private final BreakRepository breakRepository;

    // --- runs ---------------------------------------------------------------

    @PostMapping("/run")
    public ResponseEntity<ReconciliationRunResult> runReconciliation(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        LocalDate tradeDate = date != null ? date : LocalDate.now();
        return ResponseEntity.ok(reconciliationService.execute(tradeDate));
    }

    @GetMapping("/runs")
    public ResponseEntity<List<ReconciliationRun>> getRunsByDate(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        LocalDate queryDate = date != null ? date : LocalDate.now();
        return ResponseEntity.ok(reconciliationRunService.getRunsByDate(queryDate));
    }

    @GetMapping("/runs/{runId}")
    public ResponseEntity<ReconciliationRun> getRun(@PathVariable String runId) {
        return reconciliationRunService.getRun(runId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    // --- breaks -------------------------------------------------------------

    @GetMapping("/breaks")
    public ResponseEntity<List<Break>> getAllBreaks() {
        return ResponseEntity.ok(breakRepository.findAll());
    }

    @GetMapping("/breaks/open")
    public ResponseEntity<List<Break>> getOpenBreaks() {
        return ResponseEntity.ok(breakService.getOpenBreaks());
    }

    @GetMapping("/breaks/run/{runId}")
    public ResponseEntity<List<Break>> getBreaksByRun(@PathVariable String runId) {
        return ResponseEntity.ok(breakRepository.findByRunId(runId));
    }

    @GetMapping("/breaks/status/{status}")
    public ResponseEntity<List<Break>> getBreaksByStatus(
            @PathVariable Constants.BreakStatus status) {
        return ResponseEntity.ok(breakRepository.findByStatus(status));
    }

    @GetMapping("/breaks/category/{category}")
    public ResponseEntity<List<Break>> getBreaksByCategory(
            @PathVariable Constants.BreakCategory category) {
        return ResponseEntity.ok(breakRepository.findByCategory(category));
    }

    @GetMapping("/breaks/symbol/{symbol}")
    public ResponseEntity<List<Break>> getBreaksBySymbol(@PathVariable String symbol) {
        return ResponseEntity.ok(breakRepository.findBySymbol(symbol));
    }

    @GetMapping("/breaks/{breakId}/audit")
    public ResponseEntity<List<AuditLog>> getBreakAuditTrail(@PathVariable String breakId) {
        return ResponseEntity.ok(breakService.getBreakAuditTrail(breakId));
    }

    // --- resolution ---------------------------------------------------------

    @PostMapping("/runs/{runId}/auto-resolve")
    public ResponseEntity<AutoResolutionResult> autoResolve(@PathVariable String runId) {
        log.info("Auto-resolution requested for runId={}", runId);
        return ResponseEntity.ok(breakService.startAutoResolving(runId));
    }

    @PatchMapping("/breaks/{breakId}/review")
    public ResponseEntity<Break> markUnderReview(
            @PathVariable String breakId,
            @RequestParam(required = false, defaultValue = "") String note) {
        return breakService.markUnderReview(breakId, note)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PatchMapping("/breaks/{breakId}/close")
    public ResponseEntity<Break> closeBreakManual(
            @PathVariable String breakId,
            @RequestParam String note) {
        log.info("Manual close requested for breakId={}", breakId);
        return breakService.closeBreakManual(breakId, note)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

}
