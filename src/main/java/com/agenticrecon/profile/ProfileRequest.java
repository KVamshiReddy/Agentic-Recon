package com.agenticrecon.profile;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * A full replacement of the profile's settings. Who made the change is taken
 * from the signed-in user. The range and ordering checks live in
 * {@link ProfileService#update}.
 */
public record ProfileRequest(
        @NotBlank @Size(max = 200) String name,
        @NotNull Integer ledgerScale,
        @NotNull Integer settlementScale,
        @NotNull RoundingMode settlementRounding,
        @NotNull BigDecimal roundingThreshold,
        @NotNull BigDecimal criticalThreshold,
        @NotNull Boolean autoResolveEnabled
) {
}
