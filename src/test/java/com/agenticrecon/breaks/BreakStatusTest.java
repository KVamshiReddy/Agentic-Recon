package com.agenticrecon.breaks;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static com.agenticrecon.breaks.BreakStatus.AUTO_RESOLVED;
import static com.agenticrecon.breaks.BreakStatus.CLOSED;
import static com.agenticrecon.breaks.BreakStatus.DETECTED;
import static com.agenticrecon.breaks.BreakStatus.ESCALATED;
import static com.agenticrecon.breaks.BreakStatus.SUPERSEDED;
import static com.agenticrecon.breaks.BreakStatus.UNDER_REVIEW;
import static org.assertj.core.api.Assertions.assertThat;

class BreakStatusTest {

    @Test
    void openStatusesCanBeWorked() {
        assertThat(DETECTED.canTransitionTo(UNDER_REVIEW)).isTrue();
        assertThat(DETECTED.canTransitionTo(AUTO_RESOLVED)).isTrue();
        assertThat(UNDER_REVIEW.canTransitionTo(ESCALATED)).isTrue();
        assertThat(ESCALATED.canTransitionTo(UNDER_REVIEW)).isTrue();
        assertThat(ESCALATED.canTransitionTo(CLOSED)).isTrue();
        assertThat(UNDER_REVIEW.canTransitionTo(SUPERSEDED)).isTrue();
    }

    @Test
    void onlyDetectedBreaksCanBeAutoResolved() {
        assertThat(UNDER_REVIEW.canTransitionTo(AUTO_RESOLVED)).isFalse();
        assertThat(ESCALATED.canTransitionTo(AUTO_RESOLVED)).isFalse();
    }

    @Test
    void noStatusTransitionsToItself() {
        for (BreakStatus status : BreakStatus.values()) {
            assertThat(status.canTransitionTo(status)).as(status.name()).isFalse();
        }
    }

    @ParameterizedTest
    @EnumSource(value = BreakStatus.class, names = {"AUTO_RESOLVED", "CLOSED", "SUPERSEDED"})
    void terminalStatusesNeverReopen(BreakStatus terminal) {
        assertThat(terminal.isOpen()).isFalse();
        for (BreakStatus target : BreakStatus.values()) {
            assertThat(terminal.canTransitionTo(target)).as(terminal + " -> " + target).isFalse();
        }
    }

}
