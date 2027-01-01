package com.agenticrecon.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The secret from the link. In the body, not the address, so it stays out of server logs. */
public record InviteTokenRequest(
        @NotBlank @Size(max = 100) String token
) {
}
