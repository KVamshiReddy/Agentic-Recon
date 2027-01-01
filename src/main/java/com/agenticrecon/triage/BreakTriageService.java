package com.agenticrecon.triage;

import com.agenticrecon.audit.AuditLog;
import com.agenticrecon.audit.AuditService;
import com.agenticrecon.breaks.Break;
import com.agenticrecon.breaks.BreakCategory;
import com.agenticrecon.breaks.BreakRepository;
import com.agenticrecon.breaks.BreakService;
import com.agenticrecon.breaks.BreakStatus;
import com.agenticrecon.common.error.ApiException;
import com.agenticrecon.common.error.ConflictException;
import com.agenticrecon.common.error.ServiceUnavailableException;
import com.agenticrecon.connections.ConnectionsService;
import com.agenticrecon.monitoring.ReconMetrics;
import com.agenticrecon.profile.ProfileService;
import com.agenticrecon.profile.ReconciliationProfile;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * AI triage of breaks, started by a person, or by the operations check for a
 * run's new serious breaks ({@link #triageAutomatically}).
 *
 * The AI ({@link BreakTriager}) only reads. This class decides what is
 * recorded: a note with the AI's findings, always, and an escalation when the
 * AI recommends one. It never closes a break, and never moves one out of
 * ESCALATED: a person makes the final call. Everything it records carries the
 * actor {@value #ACTOR} in the audit trail, and the note names who
 * asked for it.
 *
 * Deliberately not @Transactional: the AI call can take many seconds, and must
 * not hold a database connection or lock the break meanwhile. The findings are
 * recorded afterwards, in one transaction, by BreakService.recordTriage.
 */
@Service
@Slf4j
public class BreakTriageService {

    /** Audit actors starting with this are AI agents. */
    public static final String ACTOR_PREFIX = AuditService.AGENT_ACTOR_PREFIX;
    public static final String ACTOR = ACTOR_PREFIX + "triage";

    /** Who asked, in the note, when nobody did. */
    static final String AUTOMATIC = "the operations check, automatically";

    private static final String LIKELY_CAUSE = "Likely cause: ";
    private static final String EVIDENCE = "Evidence: ";

    /** The kinds of break a whole-date triage looks at. ROUNDING breaks are resolved automatically. */
    static final Set<BreakCategory> CATEGORIES = EnumSet.of(BreakCategory.TOLERANCE_EXCEEDED,
            BreakCategory.CRITICAL, BreakCategory.MISSING_SETTLEMENT, BreakCategory.MISSING_INTERNAL);

    private final BreakTriager triager;
    private final BreakService breakService;
    private final BreakRepository breakRepository;
    private final AuditService auditService;
    private final ProfileService profileService;
    private final ConnectionsService connectionsService;
    private final int maxBreaksPerRequest;
    private final int automaticBreaksPerRun;
    private final ReconMetrics metrics;

    public BreakTriageService(BreakTriager triager, BreakService breakService, BreakRepository breakRepository,
                              AuditService auditService, ProfileService profileService,
                              ConnectionsService connectionsService, ReconMetrics metrics,
                              @Value("${app.triage.max-breaks-per-request}") int maxBreaksPerRequest,
                              @Value("${app.triage.automatic-breaks-per-run}") int automaticBreaksPerRun) {
        this.triager = triager;
        this.breakService = breakService;
        this.breakRepository = breakRepository;
        this.auditService = auditService;
        this.profileService = profileService;
        this.connectionsService = connectionsService;
        this.maxBreaksPerRequest = maxBreaksPerRequest;
        this.automaticBreaksPerRun = automaticBreaksPerRun;
        this.metrics = metrics;
    }

    /** Why this company can't use the AI, or null when it can. */
    public String problem(Long companyId) {
        if (!triager.enabled()) {
            return "AI isn't set up on this server.";
        }
        if (!connectionsService.aiAllowed(companyId)) {
            return "AI is switched off for your company. An admin can switch it on under Connections.";
        }
        return null;
    }

    /** Triages one open break, whatever its kind. */
    public TriageResponse triage(Long companyId, String breakId, String requestedBy) {
        requireEnabled(companyId);
        Break b = breakService.get(companyId, breakId);
        if (!b.getStatus().isOpen()) {
            throw new ConflictException("Break " + breakId + " is " + b.getStatus()
                    + ": only open breaks are triaged");
        }
        BreakStatus before = b.getStatus();
        ReconciliationProfile profile = profileService.current(companyId);

        long started = System.nanoTime();
        TriageFinding finding;
        try {
            finding = triager.investigate(b, profile);
        } catch (TriageFailedException e) {
            metrics.recordTriage(companyId, ReconMetrics.TRIAGE_FAILED, Duration.ofNanos(System.nanoTime() - started));
            throw e;
        }
        String outcome = finding.escalate() ? ReconMetrics.TRIAGE_ESCALATED : ReconMetrics.TRIAGE_NOTED;
        metrics.recordTriage(companyId, outcome, Duration.ofNanos(System.nanoTime() - started));

        String escalationNote = null;
        if (finding.escalate()) {
            escalationNote = "AI triage recommends escalation: " + finding.likelyCause();
        }
        Break after = breakService.recordTriage(companyId, breakId, ACTOR, note(finding, requestedBy),
                escalationNote);

        boolean escalated = before != BreakStatus.ESCALATED && after.getStatus() == BreakStatus.ESCALATED;
        log.info("AI triage of {} for {}: cause={} escalate={} confidence={}", breakId, requestedBy,
                finding.cause(), finding.escalate(), finding.confidence());
        return new TriageResponse(after.getBreakId(), after.getSymbol(), finding.likelyCause(), finding.evidence(),
                finding.nextStep(), finding.confidence(), finding.escalate(), escalated, after.getStatus());
    }

    /**
     * Triages a trade date's open breaks that need it, oldest first, at most
     * {@code app.triage.max-breaks-per-request} per call. Breaks the AI triage
     * already looked at are skipped, so calling again carries on where the last
     * call stopped. One break at a time: the AI is asked once per break.
     */
    public TriageDateResponse triageDate(Long companyId, LocalDate tradeDate, String requestedBy) {
        requireEnabled(companyId);
        List<Break> open = breakRepository.findByCompanyIdAndTradeDateAndStatusInOrderByIdAsc(
                companyId, tradeDate, BreakStatus.OPEN);

        List<TriageResponse> triaged = new ArrayList<>();
        List<TriageDateResponse.Failure> failed = new ArrayList<>();
        int skippedAlreadyTriaged = 0;
        int skippedRounding = 0;
        int leftForLater = 0;
        boolean stopped = false;

        for (Break b : open) {
            if (!CATEGORIES.contains(b.getCategory())) {
                skippedRounding++;
                continue;
            }
            if (alreadyTriaged(b)) {
                skippedAlreadyTriaged++;
                continue;
            }
            if (stopped || triaged.size() + failed.size() >= maxBreaksPerRequest) {
                leftForLater++;
                continue;
            }
            try {
                triaged.add(triage(companyId, b.getBreakId(), requestedBy));
            } catch (TriageFailedException e) {
                failed.add(new TriageDateResponse.Failure(b.getBreakId(), b.getSymbol(), e.getMessage()));
                // Most likely the AI is unreachable: don't wait on it once per remaining break.
                stopped = true;
            } catch (ApiException e) {
                // For example closed by someone meanwhile: note it and carry on.
                failed.add(new TriageDateResponse.Failure(b.getBreakId(), b.getSymbol(), e.getMessage()));
            }
        }
        return new TriageDateResponse(tradeDate, triaged, failed, skippedAlreadyTriaged, skippedRounding,
                leftForLater);
    }

    /**
     * Triages the first few of a run's new serious breaks without anyone asking,
     * at most {@code app.triage.automatic-breaks-per-run}. Never throws: the
     * alert about these breaks must go out whether or not the AI answers.
     *
     * @param breaks the run's new serious breaks, most important first
     */
    public void triageAutomatically(List<Break> breaks) {
        if (breaks.isEmpty() || problem(breaks.get(0).getCompanyId()) != null) {
            return;
        }
        int limit = Math.min(automaticBreaksPerRun, breaks.size());
        for (int i = 0; i < limit; i++) {
            Break b = breaks.get(i);
            if (alreadyTriaged(b)) {
                continue;
            }
            try {
                triage(b.getCompanyId(), b.getBreakId(), AUTOMATIC);
            } catch (ConflictException e) {
                // Closed by someone meanwhile: carry on.
                log.info("Automatic triage of {} skipped: {}", b.getBreakId(), e.getMessage());
            } catch (RuntimeException e) {
                // Most likely the AI is unreachable: don't wait on it once per remaining break.
                log.warn("Automatic triage stopped at {}: {}", b.getBreakId(), e.toString());
                return;
            }
        }
    }

    /** The likely cause from the break's latest AI triage note, or null if it has none. */
    public String likelyCause(Break b) {
        String note = null;
        for (AuditLog entry : auditService.trail(b.getCompanyId(), AuditService.ENTITY_BREAK, b.getBreakId())) {
            if (ACTOR.equals(entry.getActor()) && "NOTE".equals(entry.getAction())) {
                note = entry.getDetail();
            }
        }
        if (note == null) {
            return null;
        }
        int start = note.indexOf(LIKELY_CAUSE);
        int end = note.indexOf(EVIDENCE);
        if (start < 0 || end < start) {
            return null;
        }
        return note.substring(start + LIKELY_CAUSE.length(), end).strip();
    }

    private boolean alreadyTriaged(Break b) {
        List<AuditLog> trail = auditService.trail(b.getCompanyId(), AuditService.ENTITY_BREAK, b.getBreakId());
        for (AuditLog entry : trail) {
            if (ACTOR.equals(entry.getActor()) && "NOTE".equals(entry.getAction())) {
                return true;
            }
        }
        return false;
    }

    private void requireEnabled(Long companyId) {
        if (!triager.enabled()) {
            throw new ServiceUnavailableException(
                    "AI triage is switched off (set AI_CHAT_MODEL=bedrock-converse to turn it on)");
        }
        String problem = problem(companyId);
        if (problem != null) {
            throw new ConflictException(problem);
        }
    }

    /** The note recorded on the break: findings first, then who asked and how sure the AI is. */
    static String note(TriageFinding finding, String requestedBy) {
        return "AI triage, asked for by " + requestedBy + " (confidence " + finding.confidence() + ").\n"
                + LIKELY_CAUSE + finding.likelyCause() + "\n"
                + EVIDENCE + finding.evidence() + "\n"
                + "Next step: " + finding.nextStep() + "\n"
                + "An AI suggestion: check it before acting on it.";
    }

}
