package com.agenticrecon.auth;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * What happened to an invitation. When the email went out, the link is not shown
 * to anyone else. When it didn't, {@code token} lets the admin pass the link on:
 * the page is {@code /join#<token>}.
 */
public record InviteResponse(
        String username,
        String email,
        boolean emailed,
        @Schema(nullable = true) String problem,
        @Schema(nullable = true) String token
) {
}
