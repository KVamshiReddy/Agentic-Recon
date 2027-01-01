package com.agenticrecon.auth;

/** The new person, and what happened to their invitation (null when they were given a password). */
public record CreatedUserResponse(
        String username,
        String displayName,
        PersonStatus status,
        InviteResponse invite
) {
}
