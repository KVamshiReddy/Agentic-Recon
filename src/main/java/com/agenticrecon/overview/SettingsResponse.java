package com.agenticrecon.overview;

import java.time.LocalDate;
import java.util.List;

/**
 * The engine's working settings, for the UI to explain itself with real values.
 *
 * @param currentTradeDate   today in the market zone, or the last business day
 * @param holidays           configured non-weekend closures, sorted
 * @param roundingThreshold  differences up to this many shares are rounding (plain decimal string)
 * @param criticalThreshold  differences above this many shares are critical (plain decimal string)
 */
public record SettingsResponse(
        LocalDate currentTradeDate,
        String zone,
        List<LocalDate> holidays,
        String roundingThreshold,
        String criticalThreshold,
        boolean autoResolveEnabled
) {
}
