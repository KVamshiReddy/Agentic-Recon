package com.agenticrecon.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Changes a person's name, role, or whether they can sign in. */
public record UpdateUserRequest(
        @NotBlank @Size(max = 200) String displayName,
        @NotNull Role role,
        @NotNull Boolean enabled
) {
}
