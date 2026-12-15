package com.agenticrecon.auth;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/** An API key without the key itself, which is only shown once, when it is created. */
public record ApiKeyResponse(
        Long id,
        String name,
        String keyPrefix,
        Role role,
        LocalDateTime createdAt,
        String createdBy,
        @Schema(nullable = true) LocalDateTime lastUsedAt,
        @Schema(nullable = true) LocalDateTime revokedAt,
        boolean active
) {

    public static ApiKeyResponse from(ApiKey key) {
        return new ApiKeyResponse(key.getId(), key.getName(), key.getKeyPrefix(), key.getRole(),
                key.getCreatedAt(), key.getCreatedBy(), key.getLastUsedAt(), key.getRevokedAt(), key.isActive());
    }

}
