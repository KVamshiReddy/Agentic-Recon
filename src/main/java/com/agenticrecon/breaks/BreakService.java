package com.agenticrecon.breaks;

import com.agenticrecon.audit.AuditLog;
import com.agenticrecon.audit.AuditService;
import com.agenticrecon.common.Decimals;
import com.agenticrecon.common.TradingCalendar;
import com.agenticrecon.common.error.ConflictException;
import com.agenticrecon.common.error.NotFoundException;
import com.agenticrecon.profile.ReconciliationProfile;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Break lifecycle: recording what a run detected, superseding stale breaks,
 * auto-resolving rounding artifacts, operator actions, and the audit trail
 * behind all of them.
 *
 * Every status change goes through {@link #transition}, which checks the
 * {@link BreakStatus} state machine and writes exactly one audit row in the same
 * transaction as the change.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class BreakService {

    private static final String CARRIED_OVER = "Carried over from ";

    private final BreakRepository breakRepository;
    private final BreakClassifier classifier;
    private final AuditService auditService;
    private final TradingCalendar calendar;

    /** Saves a run's breaks and an audit row for each. Called inside the run's transaction. */
    @Transactional
    public void recordDetected(List<Break> breaks, ReconciliationProfile profile) {
        breakRepository.saveAll(breaks);
        for (Break b : breaks) {
            auditService.record(b.getCompanyId(), AuditService.ENTITY_BREAK, b.getBreakId(), "DETECTED",
                    AuditService.SYSTEM_ACTOR,
                    String.format("run=%s category=%s status=%s internal=%s settled=%s difference=%s",
                            b.getRunId(), b.getCategory(), b.getStatus(),
                            orAbsent(Decimals.format(b.getInternalPosition(), profile.getLedgerScale())),
                            orAbsent(Decimals.format(b.getSettlementPosition(), profile.getSettlementScale())),
                            Decimals.format(b.getDifference(), profile.compareScale())));
        }
    }

    /**
     * Retires breaks that earlier runs left open for the same trade date. The new
     * run's findings replace them, so the open queue never shows the same
     * discrepancy twice. Closed and auto-resolved breaks are history and stay as they are.
     *
     * When the new run finds exactly the same discrepancy, what was already done
     * about it is carried over (see {@link #carryOver}).
     *
     * @param newBreaks the new run's breaks, already recorded
     */
    @Transactional
    public int supersedeOpenBreaks(Long companyId, LocalDate tradeDate, String newRunId,
                                   List<Break> newBreaks) {
        Map<String, Break> newBySymbol = new HashMap<>();
        for (Break b : newBreaks) {
            newBySymbol.put(b.getSymbol(), b);
        }
        List<Break> stale = breakRepository.findByCompanyIdAndTradeDateAndStatusInAndRunIdNot(
                companyId, tradeDate, BreakStatus.OPEN, newRunId);
        for (Break b : stale) {
            Break replacement = newBySymbol.get(b.getSymbol());
            if (replacement != null && replacement.sameDiscrepancyAs(b)) {
                carryOver(b, replacement);
            }
            transition(b, BreakStatus.SUPERSEDED, AuditService.SYSTEM_ACTOR,
                    "Superseded by run " + newRunId);
        }
        if (!stale.isEmpty()) {
            log.info("Superseded {} open breaks for {} (new run {})", stale.size(), tradeDate, newRunId);
        }
        return stale.size();
    }

    /**
     * An unchanged break is not news: it isn't reported as ageing again, and it
     * keeps the AI triage's note, so the AI isn't asked (and paid) twice. If the
     * triaged break was escalated, the new one is too, because the triage that
     * would have escalated it won't run again.
     */
    private void carryOver(Break earlier, Break replacement) {
        replacement.carryOverAgeingReport(earlier);

        AuditLog triageNote = null;
        for (AuditLog entry : auditService.trail(earlier.getCompanyId(), AuditService.ENTITY_BREAK,
                earlier.getBreakId())) {
            if (entry.getActor().startsWith(AuditService.AGENT_ACTOR_PREFIX) && "NOTE".equals(entry.getAction())) {
                triageNote = entry;
            }
        }
        if (triageNote == null) {
            return;
        }

        String note = triageNote.getDetail();
        // A note carried over before already names the break it was written for.
        if (!note.startsWith(CARRIED_OVER)) {
            note = CARRIED_OVER + earlier.getBreakId() + ", unchanged in this run.\n" + note;
        }
        auditService.record(replacement.getCompanyId(), AuditService.ENTITY_BREAK, replacement.getBreakId(),
                "NOTE", triageNote.getActor(), note);
        if (earlier.getStatus() == BreakStatus.ESCALATED && replacement.getStatus() != BreakStatus.ESCALATED) {
            transition(replacement, BreakStatus.ESCALATED, AuditService.SYSTEM_ACTOR,
                    "Still escalated: unchanged since " + earlier.getBreakId());
        }
    }

    /**
     * Resolves a run's ROUNDING breaks that are still DETECTED. The tolerance is
     * re-checked against the given profile rather than trusted from detection
     * time, since the two steps can run separately.
     */
    @Transactional
    public AutoResolutionResult autoResolve(String runId, ReconciliationProfile profile) {
        List<Break> candidates = breakRepository.findByCompanyIdAndRunIdAndCategoryAndStatus(
                profile.getCompanyId(), runId, BreakCategory.ROUNDING, BreakStatus.DETECTED);

        int resolved = 0;
        for (Break b : candidates) {
            String difference = Decimals.format(b.getDifference().abs(), profile.compareScale());
            if (!classifier.withinRoundingTolerance(b.getDifference(), profile)) {
                log.warn("Not auto-resolving {}: difference {} is outside the current tolerance",
                        b.getBreakId(), difference);
                continue;
            }
            transition(b, BreakStatus.AUTO_RESOLVED, AuditService.SYSTEM_ACTOR,
                    "Rounding difference " + difference + " is within tolerance. Resolved automatically.");
            resolved++;
        }

        log.info("Auto-resolution for run {}: {}/{} resolved", runId, resolved, candidates.size());
        return new AutoResolutionResult(runId, candidates.size(), resolved);
    }

    /** A person or agent moves a break to UNDER_REVIEW, ESCALATED or CLOSED. */
    @Transactional
    public Break act(Long companyId, String breakId, BreakStatus target, String actor, String note) {
        Break b = get(companyId, breakId);
        if (!b.getStatus().canTransitionTo(target)) {
            throw new ConflictException("Break " + breakId + " is " + b.getStatus()
                    + " and cannot be moved to " + target);
        }
        transition(b, target, actor, note);
        return b;
    }

    @Transactional(readOnly = true)
    public Break get(Long companyId, String breakId) {
        return breakRepository.findByCompanyIdAndBreakId(companyId, breakId)
                .orElseThrow(() -> new NotFoundException("No break with id " + breakId));
    }

    @Transactional(readOnly = true)
    public Page<Break> search(BreakFilter filter, Pageable pageable) {
        return breakRepository.findAll(filter.toSpecification(), pageable);
    }

    @Transactional(readOnly = true)
    public List<AuditLog> auditTrail(Long companyId, String breakId) {
        get(companyId, breakId);
        return auditService.trail(companyId, AuditService.ENTITY_BREAK, breakId);
    }

    /**
     * Adds a note to a break's audit trail without changing its status: what
     * someone (often an agent) found while looking into it.
     */
    @Transactional
    public Break addNote(Long companyId, String breakId, String actor, String note) {
        Break b = get(companyId, breakId);
        auditService.record(companyId, AuditService.ENTITY_BREAK, breakId, "NOTE", actor, note);
        return b;
    }

    /**
     * Records what the AI triage found: a note, and an escalation if it
     * recommends one, together or not at all. The break is read again here,
     * after the (slow) AI call, so a break someone closed in the meantime is
     * refused rather than changed.
     *
     * @param escalationNote null to leave the status as it is
     */
    @Transactional
    public Break recordTriage(Long companyId, String breakId, String actor, String note, String escalationNote) {
        Break b = get(companyId, breakId);
        if (!b.getStatus().isOpen()) {
            throw new ConflictException("Break " + breakId + " was " + b.getStatus()
                    + " by the time the triage finished, so nothing was recorded");
        }
        auditService.record(companyId, AuditService.ENTITY_BREAK, breakId, "NOTE", actor, note);
        if (escalationNote != null && b.getStatus() != BreakStatus.ESCALATED) {
            transition(b, BreakStatus.ESCALATED, actor, escalationNote);
        }
        return b;
    }

    private void transition(Break b, BreakStatus target, String actor, String note) {
        BreakStatus previous = b.getStatus();
        b.moveTo(target, note, calendar.now());
        auditService.record(b.getCompanyId(), AuditService.ENTITY_BREAK, b.getBreakId(), target.name(), actor,
                previous + " -> " + target + ": " + note);
    }

    private static String orAbsent(String value) {
        if (value == null) {
            return "absent";
        }
        return value;
    }

}
