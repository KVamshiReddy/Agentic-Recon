package com.agenticrecon.config;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * Engine settings, bound from the {@code reconciliation.*} block in application.yml.
 * Validated at startup: the application refuses to start with thresholds that
 * would make the severity ladder meaningless.
 *
 * @param roundingThreshold      |diff| at or below this is a ROUNDING break, safe to auto-resolve
 * @param criticalBreakThreshold |diff| above this is CRITICAL; between the two is TOLERANCE_EXCEEDED
 * @param autoResolveEnabled     whether a run auto-resolves its ROUNDING breaks as its last step
 * @param zone                   market time zone; decides what "today" is for default trade dates
 * @param holidays               non-weekend dates with no trading or settlement
 */
@Validated
@ConfigurationProperties(prefix = "reconciliation")
public record ReconciliationProperties(
        @NotNull @Positive @DefaultValue("0.00500000") BigDecimal roundingThreshold,
        @NotNull @Positive @DefaultValue("0.10000000") BigDecimal criticalBreakThreshold,
        @DefaultValue("true") boolean autoResolveEnabled,
        @NotNull @DefaultValue("America/New_York") ZoneId zone,
        @NotNull @DefaultValue List<LocalDate> holidays
) {

    @AssertTrue(message = "rounding-threshold must be lower than critical-break-threshold")
    public boolean isThresholdOrderValid() {
        return roundingThreshold == null
                || criticalBreakThreshold == null
                || roundingThreshold.compareTo(criticalBreakThreshold) < 0;
    }

}
