package com.agenticrecon.audit;

import java.time.LocalDateTime;

public record AuditEntryResponse(
        String action,
        String actor,
        String detail,
        LocalDateTime createdAt
) {

    public static AuditEntryResponse from(AuditLog log) {
        return new AuditEntryResponse(log.getAction(), log.getActor(), log.getDetail(), log.getCreatedAt());
    }

}
