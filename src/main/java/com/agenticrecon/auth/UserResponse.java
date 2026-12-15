package com.agenticrecon.auth;

import java.time.LocalDateTime;

public record UserResponse(
        String username,
        String displayName,
        Role role,
        boolean enabled,
        boolean platformAdmin,
        LocalDateTime createdAt
) {

    public static UserResponse from(AppUser user) {
        return new UserResponse(user.getUsername(), user.getDisplayName(), user.getRole(), user.isEnabled(),
                user.isPlatformAdmin(), user.getCreatedAt());
    }

}
