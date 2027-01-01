package com.agenticrecon.auth;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.ArrayList;
import java.util.List;

/**
 * Who is signed in, as the UI shows it.
 *
 * @param roles the role (ADMIN, OPERATOR or AGENT), plus PLATFORM_ADMIN for the
 *              person who may create companies
 * @param email where links to choose a password go, or null
 * @param apiKey true when the caller is a program using an API key
 */
public record AuthUserResponse(
        String username,
        String displayName,
        CompanyRef company,
        List<String> roles,
        @Schema(nullable = true) String email,
        boolean apiKey
) {

    public record CompanyRef(String code, String name) {
    }

    public static AuthUserResponse from(SignedInUser user, String email) {
        List<String> roles = new ArrayList<>();
        roles.add(user.role().name());
        if (user.platformAdmin()) {
            roles.add(SignedInUser.PLATFORM_ADMIN);
        }
        return new AuthUserResponse(user.getUsername(), user.displayName(),
                new CompanyRef(user.companyCode(), user.companyName()), roles, email, user.isApiKey());
    }

}
