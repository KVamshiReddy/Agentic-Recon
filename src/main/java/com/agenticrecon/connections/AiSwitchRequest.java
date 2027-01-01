package com.agenticrecon.connections;

import jakarta.validation.constraints.NotNull;

public record AiSwitchRequest(
        @NotNull Boolean enabled
) {
}
