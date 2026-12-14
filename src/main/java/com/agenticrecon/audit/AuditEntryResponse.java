package com.agenticrecon.audit;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

public record AuditEntryResponse(
        String action,
        String actor,
        @Schema(nullable = true) String detail,
        LocalDateTime createdAt
) {

    public static AuditEntryResponse from(AuditLog log) {
        return new AuditEntryResponse(log.getAction(), log.getActor(), log.getDetail(), log.getCreatedAt());
    }

}
