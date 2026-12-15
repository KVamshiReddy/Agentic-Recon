package com.agenticrecon.reconciliation;

import com.agenticrecon.auth.SignedInUser;
import com.agenticrecon.breaks.AutoResolutionResult;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/runs")
@RequiredArgsConstructor
public class RunController {

    private final ReconciliationService reconciliationService;
    private final ReconciliationRunService runService;

    /** Reconcile a trade date against its loaded settlement. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RunResponse run(
            @AuthenticationPrincipal SignedInUser user,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate tradeDate) {
        return RunResponse.from(reconciliationService.execute(user.companyId(), tradeDate));
    }

    /** All runs, newest first, optionally for one trade date. */
    @GetMapping
    public Page<RunResponse> list(
            @AuthenticationPrincipal SignedInUser user,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate tradeDate,
            @ParameterObject @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable) {
        return runService.list(user.companyId(), tradeDate, pageable).map(RunResponse::from);
    }

    @GetMapping("/{runId}")
    public RunResponse get(@AuthenticationPrincipal SignedInUser user, @PathVariable String runId) {
        return RunResponse.from(runService.get(user.companyId(), runId));
    }

    @PostMapping("/{runId}/auto-resolve")
    public AutoResolutionResult autoResolve(@AuthenticationPrincipal SignedInUser user,
                                            @PathVariable String runId) {
        return reconciliationService.autoResolve(user.companyId(), runId);
    }

}
