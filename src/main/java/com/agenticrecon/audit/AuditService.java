package com.agenticrecon.audit;

import com.agenticrecon.common.TradingCalendar;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * The only writer of audit_log. Joins the caller's transaction, so an audit row
 * is committed exactly when the change it describes is, and never on its own.
 */
@Service
@RequiredArgsConstructor
public class AuditService {

    /** Actor name for actions the engine takes by itself. */
    public static final String SYSTEM_ACTOR = "system";

    /** Audit actors starting with this are the app's own AI agents. */
    public static final String AGENT_ACTOR_PREFIX = "agent:";

    public static final String ENTITY_BREAK = "BREAK";
    public static final String ENTITY_SETTLEMENT = "SETTLEMENT";
    public static final String ENTITY_PROFILE = "PROFILE";
    public static final String ENTITY_USER = "USER";
    public static final String ENTITY_API_KEY = "API_KEY";
    public static final String ENTITY_COMPANY = "COMPANY";
    /** A company's Slack channel or AI switch. */
    public static final String ENTITY_CONNECTION = "CONNECTION";
    public static final String ENTITY_COLUMN_MAPPING = "COLUMN_MAPPING";
    /** A ledger fill, by its fill id. */
    public static final String ENTITY_TRADE = "TRADE";

    private final AuditLogRepository auditLogRepository;
    private final TradingCalendar calendar;

    @Transactional
    public void record(Long companyId, String entityType, String entityId, String action,
                       String actor, String detail) {
        auditLogRepository.save(AuditLog.builder()
                .companyId(companyId)
                .entityType(entityType)
                .entityId(entityId)
                .action(action)
                .actor(actor)
                .detail(detail)
                .createdAt(calendar.now())
                .build());
    }

    public List<AuditLog> trail(Long companyId, String entityType, String entityId) {
        return auditLogRepository.findByCompanyIdAndEntityTypeAndEntityIdOrderByIdAsc(companyId, entityType, entityId);
    }

}
