package com.agenticrecon.breaks;

import com.agenticrecon.audit.AuditLog;
import com.agenticrecon.audit.AuditLogRepository;
import com.agenticrecon.config.ReconciliationProperties;
import com.agenticrecon.constants.Constants;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Break lifecycle: auto-resolution of rounding artifacts, manual closure by
 * operations, and the audit trail behind both.
 *
 * Only ROUNDING breaks are ever auto-resolved, and the threshold is re-checked
 * here rather than trusted from detection time. Detection and resolution are
 * separate steps that a human can run independently, so the second one does not
 * assume the first was run with the same configuration.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class BreakService {

    private static final String ENTITY_TYPE = "BREAK";

    private final ReconciliationProperties properties;
    private final BreakRepository breakRepository;
    private final AuditLogRepository auditLogRepository;

    @Transactional
    public AutoResolutionResult startAutoResolving(String runId) {

        if (!properties.isAutoResolveEnabled()) {
            log.info("Auto-resolution is disabled - leaving rounding breaks for review: runId={}", runId);
            return AutoResolutionResult.builder()
                    .runId(runId)
                    .candidates(0)
                    .autoResolved(0)
                    .enabled(false)
                    .build();
        }

        List<Break> candidates = breakRepository.findByRunIdAndCategoryAndStatus(
                runId,
                Constants.BreakCategory.ROUNDING,
                Constants.BreakStatus.DETECTED);

        log.info("Auto-resolving rounding breaks: runId={} candidates={}", runId, candidates.size());

        int resolved = 0;

        for (Break b : candidates) {
            if (b.getDifference().abs().compareTo(properties.getRoundingThreshold()) > 0) {
                log.warn("Skipping break {} - difference {} is outside the current tolerance {}",
                        b.getBreakId(), b.getDifference().abs(), properties.getRoundingThreshold());
                continue;
            }

            b.setStatus(Constants.BreakStatus.AUTO_RESOLVED);
            b.setResolvedAt(LocalDateTime.now());
            b.setResolutionNote(String.format(
                    "AUTO_RESOLVED: rounding difference %s is within tolerance %s",
                    b.getDifference().abs(), properties.getRoundingThreshold()));

            breakRepository.save(b);

            auditLogRepository.save(AuditLog.builder()
                    .entityType(ENTITY_TYPE)
                    .entityId(b.getBreakId())
                    .action("AUTO_RESOLVED")
                    .detail(String.format("symbol=%s internal=%s settled=%s difference=%s",
                            b.getSymbol(), b.getInternalPosition(),
                            b.getSettlementPosition(), b.getDifference()))
                    .build());

            resolved++;
            log.info("Auto-resolved break {} - symbol={} difference={}",
                    b.getBreakId(), b.getSymbol(), b.getDifference());
        }

        log.info("Auto-resolution complete - runId={} resolved={}/{}", runId, resolved, candidates.size());

        return AutoResolutionResult.builder()
                .runId(runId)
                .candidates(candidates.size())
                .autoResolved(resolved)
                .enabled(true)
                .build();
    }

    @Transactional
    public Optional<Break> closeBreakManual(String breakId, String resolutionNote) {
        Optional<Break> found = breakRepository.findByBreakId(breakId);

        if (found.isEmpty()) {
            log.warn("No break found with id={}", breakId);
            return Optional.empty();
        }

        Break b = found.get();

        if (b.getStatus() == Constants.BreakStatus.CLOSED) {
            log.warn("Break {} is already closed", breakId);
            return Optional.of(b);
        }

        Constants.BreakStatus previousStatus = b.getStatus();

        b.setStatus(Constants.BreakStatus.CLOSED);
        b.setResolvedAt(LocalDateTime.now());
        b.setResolutionNote(resolutionNote);

        breakRepository.save(b);

        auditLogRepository.save(AuditLog.builder()
                .entityType(ENTITY_TYPE)
                .entityId(breakId)
                .action("MANUALLY_CLOSED")
                .detail(String.format("status %s -> CLOSED. note=%s", previousStatus, resolutionNote))
                .build());

        log.info("Break manually closed: breakId={} previousStatus={}", breakId, previousStatus);

        return Optional.of(b);
    }

    @Transactional
    public Optional<Break> markUnderReview(String breakId, String note) {
        Optional<Break> found = breakRepository.findByBreakId(breakId);

        if (found.isEmpty()) {
            log.warn("No break found with id={}", breakId);
            return Optional.empty();
        }

        Break b = found.get();
        Constants.BreakStatus previousStatus = b.getStatus();

        b.setStatus(Constants.BreakStatus.UNDER_REVIEW);
        breakRepository.save(b);

        auditLogRepository.save(AuditLog.builder()
                .entityType(ENTITY_TYPE)
                .entityId(breakId)
                .action("MARKED_UNDER_REVIEW")
                .detail(String.format("status %s -> UNDER_REVIEW. note=%s", previousStatus, note))
                .build());

        return Optional.of(b);
    }

    /** Everything an operator still has to act on. */
    public List<Break> getOpenBreaks() {
        return breakRepository.findByStatusIn(List.of(
                Constants.BreakStatus.DETECTED,
                Constants.BreakStatus.UNDER_REVIEW,
                Constants.BreakStatus.ESCALATED));
    }

    public List<AuditLog> getBreakAuditTrail(String breakId) {
        return auditLogRepository.findByEntityTypeAndEntityId(ENTITY_TYPE, breakId);
    }

}
