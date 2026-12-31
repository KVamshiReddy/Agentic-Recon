package com.agenticrecon.fix;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;

/**
 * A change to the ledger that would clear a break, checked against the figures
 * by {@link FixFinder}. Nothing changes until a person approves it.
 *
 * @param fillId      the fill to cancel or move
 * @param tradeDate   the trade date it is booked on now
 * @param moveTo      the right trade date, or null when the fill is only cancelled
 * @param explanation why this looks right, in plain words
 */
public record ProposedFix(
        FixKind kind,
        String fillId,
        LocalDate tradeDate,
        @Schema(nullable = true) LocalDate moveTo,
        String explanation
) {
}
