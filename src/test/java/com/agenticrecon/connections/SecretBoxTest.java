package com.agenticrecon.connections;

import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Secrets are stored encrypted, and only readable with the right key, for the company they belong to. */
class SecretBoxTest {

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);

    @Test
    void readsBackWhatItLockedAndNeverTheSameWayTwice() {
        SecretBox box = new SecretBox(KEY);
        String first = box.lock("the secret", "company 1");

        assertThat(first).doesNotContain("secret").isNotEqualTo(box.lock("the secret", "company 1"));
        assertThat(box.unlock(first, "company 1")).isEqualTo("the secret");
    }

    @Test
    void refusesAnotherCompanysSecretAnotherKeyAndChangedText() {
        SecretBox box = new SecretBox(KEY);
        String locked = box.lock("the secret", "company 1");
        byte[] otherKey = new byte[32];
        otherKey[0] = 1;
        SecretBox other = new SecretBox(Base64.getEncoder().encodeToString(otherKey));

        assertThatThrownBy(() -> box.unlock(locked, "company 2")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> other.unlock(locked, "company 1")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> box.unlock("AAAA" + locked.substring(4), "company 1"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void worksWithoutAKeyUntilItIsNeededButRefusesABadOne() {
        SecretBox none = new SecretBox("");
        assertThat(none.ready()).isFalse();
        assertThatThrownBy(() -> none.lock("x", "company 1")).hasMessageContaining("SECRETS_KEY");

        assertThatThrownBy(() -> new SecretBox("too-short")).hasMessageContaining("SECRETS_KEY")
                .hasMessageNotContaining("too-short");
    }

}
