package com.agenticrecon.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** An admin setting someone's password, e.g. after they forgot it. */
public record SetPasswordRequest(
        @NotBlank @Size(max = 200) String password
) {
}
