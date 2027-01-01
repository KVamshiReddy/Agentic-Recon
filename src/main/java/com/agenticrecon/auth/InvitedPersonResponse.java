package com.agenticrecon.auth;

/** Who a link is for, shown on the page where they choose their password. */
public record InvitedPersonResponse(
        String username,
        String displayName,
        String companyName
) {
}
