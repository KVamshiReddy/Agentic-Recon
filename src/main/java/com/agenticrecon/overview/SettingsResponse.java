package com.agenticrecon.overview;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

/**
 * The engine's working settings, for the UI to explain itself with real values.
 *
 * @param currentTradeDate   today in the market zone, or the last trading day
 * @param holidays           weekdays the exchange is closed (no trade dates), sorted, from five years
 *                           back to five years ahead
 * @param settlementHolidays weekdays nothing settles (bank holidays and Good Friday), sorted, same span
 * @param roundingThreshold  differences up to this many shares are rounding (plain decimal string)
 * @param criticalThreshold  differences above this many shares are critical (plain decimal string)
 * @param ledgerScale        decimal places our ledger keeps
 * @param settlementScale    decimal places the counterparty settles at
 * @param settlementRounding how the counterparty rounds down to settlementScale
 * @param aiEnabled          this company can use the AI features (column suggestions, break triage)
 * @param aiProblem          why it can't, or null
 * @param apiDocsEnabled     the Swagger pages are served, so the UI may link to them
 */
public record SettingsResponse(
        LocalDate currentTradeDate,
        String zone,
        List<LocalDate> holidays,
        List<LocalDate> settlementHolidays,
        String roundingThreshold,
        String criticalThreshold,
        boolean autoResolveEnabled,
        int ledgerScale,
        int settlementScale,
        RoundingMode settlementRounding,
        boolean aiEnabled,
        @Schema(nullable = true) String aiProblem,
        boolean apiDocsEnabled
) {
}
