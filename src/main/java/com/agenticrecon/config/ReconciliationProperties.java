package com.agenticrecon.config;

import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * Calendar settings, bound from the {@code reconciliation.*} block in application.yml.
 *
 * Precision, rounding and thresholds are not here: they belong to the
 * reconciliation profile (see {@code profile/ReconciliationProfile}), which is
 * stored in the database and can be changed through {@code PUT /api/profile}.
 *
 * @param zone     market time zone; decides what "today" is for default trade dates
 * @param holidays non-weekend dates with no trading or settlement
 */
@Validated
@ConfigurationProperties(prefix = "reconciliation")
public record ReconciliationProperties(
        @NotNull @DefaultValue("America/New_York") ZoneId zone,
        @NotNull @DefaultValue List<LocalDate> holidays
) {
}
