package com.agenticrecon.auth;

/**
 * A new API key. {@code key} is shown this once and never stored: only its
 * hash is kept, so a lost key is revoked and replaced, never recovered.
 */
public record CreatedApiKeyResponse(
        String key,
        ApiKeyResponse apiKey
) {
}
