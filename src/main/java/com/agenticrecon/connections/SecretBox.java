package com.agenticrecon.connections;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

/**
 * Encrypts the secrets kept in the database (AES-256-GCM). The key is
 * SECRETS_KEY, which is never in the database, so a copy of the database alone
 * gives nothing away.
 *
 * Each secret is tied to its owner: text copied to another company's row can't
 * be read there.
 */
@Component
public class SecretBox {

    private static final String CIPHER = "AES/GCM/NoPadding";
    private static final int KEY_BYTES = 32;
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecureRandom random = new SecureRandom();
    /** Null when SECRETS_KEY is not set. */
    private final SecretKeySpec key;

    public SecretBox(@Value("${app.secrets-key:}") String base64Key) {
        if (base64Key.isBlank()) {
            this.key = null;
            return;
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(base64Key.trim());
        } catch (IllegalArgumentException e) {
            bytes = new byte[0];
        }
        if (bytes.length != KEY_BYTES) {
            throw new IllegalStateException("SECRETS_KEY must be 32 random bytes in Base64. See .env.example.");
        }
        this.key = new SecretKeySpec(bytes, "AES");
    }

    public boolean ready() {
        return key != null;
    }

    public String lock(String secret, String owner) {
        requireKey();
        try {
            // Never used twice with the same key: GCM depends on it.
            byte[] nonce = new byte[NONCE_BYTES];
            random.nextBytes(nonce);
            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
            cipher.updateAAD(owner.getBytes(StandardCharsets.UTF_8));
            byte[] locked = cipher.doFinal(secret.getBytes(StandardCharsets.UTF_8));

            byte[] result = Arrays.copyOf(nonce, NONCE_BYTES + locked.length);
            System.arraycopy(locked, 0, result, NONCE_BYTES, locked.length);
            return Base64.getEncoder().encodeToString(result);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("The secret could not be encrypted", e);
        }
    }

    /** Fails when the key, the owner or the stored text is not the one it was locked with. */
    public String unlock(String locked, String owner) {
        requireKey();
        try {
            byte[] bytes = Base64.getDecoder().decode(locked);
            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, bytes, 0, NONCE_BYTES));
            cipher.updateAAD(owner.getBytes(StandardCharsets.UTF_8));
            byte[] secret = cipher.doFinal(bytes, NONCE_BYTES, bytes.length - NONCE_BYTES);
            return new String(secret, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("The stored secret can't be read with this SECRETS_KEY", e);
        }
    }

    private void requireKey() {
        if (key == null) {
            throw new IllegalStateException("SECRETS_KEY is not set");
        }
    }

}
