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
 * The US exchange and settlement holidays are worked out from their rules (see
 * {@code common/UsMarketHolidays}); only one-off closures, which no rule can
 * predict, are listed here.
 *
 * Precision, rounding and thresholds are not here: they belong to the
 * reconciliation profile (see {@code profile/ReconciliationProfile}), which is
 * stored in the database and can be changed through {@code PUT /api/profile}.
 *
 * @param zone                    market time zone; decides what "today" is for default trade dates
 * @param extraMarketClosures     extra days the exchange is closed, such as a national day of mourning
 * @param extraSettlementClosures extra days nothing settles
 */
@Validated
@ConfigurationProperties(prefix = "reconciliation")
public record ReconciliationProperties(
        @NotNull @DefaultValue("America/New_York") ZoneId zone,
        @NotNull @DefaultValue List<LocalDate> extraMarketClosures,
        @NotNull @DefaultValue List<LocalDate> extraSettlementClosures
) {
}
