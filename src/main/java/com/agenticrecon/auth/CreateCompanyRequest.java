package com.agenticrecon.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * A new company, with its first admin. The company starts with the default
 * reconciliation profile (8 against 2 decimal places, HALF_UP), which its
 * admin can change. With an email the admin gets a link to choose their own
 * password; without one, a password is needed.
 */
public record CreateCompanyRequest(
        @NotBlank @Size(max = 50) String code,
        @NotBlank @Size(max = 200) String name,
        @NotBlank @Size(max = 100) String adminUsername,
        @NotBlank @Size(max = 200) String adminDisplayName,
        @Email @Size(max = 254) String adminEmail,
        @Size(max = 200) String adminPassword
) {
}
