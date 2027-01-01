package com.agenticrecon.auth;

/** The new company, and what happened to its admin's invitation (null when they were given a password). */
public record CreatedCompanyResponse(
        String code,
        String name,
        InviteResponse invite
) {
}
