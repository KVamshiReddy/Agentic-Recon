package com.agenticrecon.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * A new company, with its first admin. The company starts with the default
 * reconciliation profile (8 against 2 decimal places, HALF_UP), which its
 * admin can change.
 */
public record CreateCompanyRequest(
        @NotBlank @Size(max = 50) String code,
        @NotBlank @Size(max = 200) String name,
        @NotBlank @Size(max = 100) String adminUsername,
        @NotBlank @Size(max = 200) String adminDisplayName,
        @NotBlank @Size(max = 200) String adminPassword
) {
}
