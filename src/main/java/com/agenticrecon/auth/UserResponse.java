package com.agenticrecon.auth;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

public record UserResponse(
        String username,
        String displayName,
        Role role,
        @Schema(nullable = true) String email,
        PersonStatus status,
        boolean enabled,
        boolean platformAdmin,
        LocalDateTime createdAt
) {

    public static UserResponse from(AppUser user, PersonStatus status) {
        return new UserResponse(user.getUsername(), user.getDisplayName(), user.getRole(),
                user.getEmail(), status, user.isEnabled(),
                user.isPlatformAdmin(), user.getCreatedAt());
    }

}
