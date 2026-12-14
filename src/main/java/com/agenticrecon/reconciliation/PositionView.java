package com.agenticrecon.reconciliation;

/**
 * One symbol's two positions side by side: the 8dp ledger total and the 2dp
 * settled figure. A null side is absent. {@code difference} is ledger minus
 * settlement, treating an absent side as zero.
 */
public record PositionView(
        String symbol,
        String internalPosition,
        String settlementPosition,
        String difference,
        boolean matched
) {
}
