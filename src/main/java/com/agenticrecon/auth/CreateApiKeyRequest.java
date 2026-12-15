package com.agenticrecon.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * A key for an agent or other program.
 *
 * @param name what the key is for, e.g. "triage-agent"; the audit trail shows
 *             it as the actor "apikey:triage-agent"
 * @param role AGENT (read, add notes, review, escalate) or OPERATOR (also record
 *             trades, load settlement, run reconciliation and close breaks)
 */
public record CreateApiKeyRequest(
        @NotBlank @Size(max = 100) String name,
        @NotNull Role role
) {
}
