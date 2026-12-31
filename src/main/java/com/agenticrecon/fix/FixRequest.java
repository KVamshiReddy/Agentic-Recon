package com.agenticrecon.fix;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/** The proposed fix a person approves, exactly as it was shown to them. */
public record FixRequest(
        @NotNull FixKind kind,
        @NotBlank String fillId,
        @NotNull LocalDate tradeDate,
        @Schema(nullable = true) LocalDate moveTo
) {
}
