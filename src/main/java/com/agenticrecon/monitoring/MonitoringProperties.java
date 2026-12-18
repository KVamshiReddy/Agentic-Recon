package com.agenticrecon.monitoring;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * The {@code app.monitoring.*} block in application.yml.
 *
 * @param scheduledChecks    false stops the regular check (the metrics are still counted)
 * @param ageingBusinessDays an open break is ageing once its trade date is more than
 *                           this many business days before today
 * @param maxDetailLines     at most this many runs or breaks are listed in one alert
 */
@Validated
@ConfigurationProperties(prefix = "app.monitoring")
public record MonitoringProperties(
        @DefaultValue("true") boolean scheduledChecks,
        @DefaultValue("2") @Min(1) int ageingBusinessDays,
        @DefaultValue("20") @Min(1) int maxDetailLines
) {
}
