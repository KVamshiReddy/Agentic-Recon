package com.agenticrecon.overview;

import com.agenticrecon.breaks.CategoryCount;
import com.agenticrecon.reconciliation.RunResponse;
import com.agenticrecon.settlement.SettlementSource;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.util.List;

/**
 * Everything the dashboard needs about one trade date, in one call.
 *
 * @param latestRun           most recent run for the date, or null if none yet
 * @param changedSinceRun     trades or settlement changed after the latest run completed, so its
 *                            breaks may be out of date until the date is run again
 * @param openBreaksByCategory every category, in severity order, including zeros
 * @param openBreaksAllDates  open breaks across every trade date
 */
public record OverviewResponse(
        LocalDate tradeDate,
        LocalDate settlementDate,
        Trades trades,
        Settlement settlement,
        @Schema(nullable = true) RunResponse latestRun,
        boolean changedSinceRun,
        long openBreaks,
        List<CategoryCount> openBreaksByCategory,
        long openBreaksAllDates
) {

    public record Trades(long fills, int symbols) {
    }

    /** @param source null when no settlement is loaded */
    public record Settlement(boolean loaded, int records, @Schema(nullable = true) SettlementSource source) {
    }

}
