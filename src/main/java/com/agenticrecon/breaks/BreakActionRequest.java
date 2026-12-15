package com.agenticrecon.breaks;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * An action on a break, or a note added to it. The note is required: the audit
 * trail must always say why. Who acted is taken from the signed-in user or API
 * key, never from the request.
 */
public record BreakActionRequest(
        @NotBlank @Size(max = 2000) String note
) {
}
