package com.agenticrecon.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * A new person in the admin's company. Role is ADMIN or OPERATOR. With an email
 * they get a link to choose their own password; without one, a password is needed.
 */
public record CreateUserRequest(
        @NotBlank @Size(max = 100) String username,
        @NotBlank @Size(max = 200) String displayName,
        @Email @Size(max = 254) String email,
        @Size(max = 200) String password,
        @NotNull Role role
) {
}
