package com.agenticrecon.reconciliation;

import com.agenticrecon.breaks.BreakCategory;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * One symbol's two positions side by side: the ledger total and the settled
 * figure, each at its own precision from the profile. A null side is absent. {@code difference} is ledger minus
 * settlement, treating an absent side as zero. {@code category} is what a
 * reconciliation run would classify the difference as, or null when matched.
 */
public record PositionView(
        String symbol,
        @Schema(nullable = true) String internalPosition,
        @Schema(nullable = true) String settlementPosition,
        String difference,
        boolean matched,
        @Schema(nullable = true) BreakCategory category
) {
}
