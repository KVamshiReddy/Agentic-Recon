package com.agenticrecon.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** A new person in the admin's company. Role is ADMIN or OPERATOR. */
public record CreateUserRequest(
        @NotBlank @Size(max = 100) String username,
        @NotBlank @Size(max = 200) String displayName,
        @NotBlank @Size(max = 200) String password,
        @NotNull Role role
) {
}
