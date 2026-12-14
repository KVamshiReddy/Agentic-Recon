package com.agenticrecon.breaks;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * An operator's action on a break. Both fields are required: the audit trail
 * must always say who acted and why.
 */
public record BreakActionRequest(
        @NotBlank @Size(max = 100) String actor,
        @NotBlank @Size(max = 2000) String note
) {
}
