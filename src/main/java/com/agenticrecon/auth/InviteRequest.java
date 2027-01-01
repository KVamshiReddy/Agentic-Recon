package com.agenticrecon.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Where to send someone's link. */
public record InviteRequest(
        @NotBlank @Email @Size(max = 254) String email
) {
}
