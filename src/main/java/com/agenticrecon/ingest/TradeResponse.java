package com.agenticrecon.ingest;

import com.agenticrecon.common.Decimals;
import com.agenticrecon.ledger.TradeRecord;
import com.agenticrecon.ledger.TradeSide;
import com.agenticrecon.profile.ReconciliationProfile;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * A ledger row as the API exposes it. Numbers are plain decimal strings, at the
 * ledger precision. {@code shares} is the quantity (always positive); the side
 * says which way it moved the position. A cancelled fill is still listed, with
 * who cancelled it, when and why; it no longer counts.
 */
public record TradeResponse(
        String fillId,
        String userId,
        String symbol,
        TradeSide side,
        String shares,
        String price,
        String notional,
        LocalDate tradeDate,
        LocalDateTime createdAt,
        boolean cancelled,
        @Schema(nullable = true) LocalDateTime cancelledAt,
        @Schema(nullable = true) String cancelledBy,
        @Schema(nullable = true) String cancelReason
) {

    public static TradeResponse from(TradeRecord r, ReconciliationProfile profile) {
        int scale = profile.getLedgerScale();
        return new TradeResponse(
                r.getFillId(),
                r.getUserId(),
                r.getSymbol(),
                r.getSide(),
                Decimals.format(r.getShares(), scale),
                Decimals.format(r.getPrice(), scale),
                Decimals.format(r.getNotional(), scale),
                r.getTradeDate(),
                r.getCreatedAt(),
                r.isCancelled(),
                r.getCancelledAt(),
                r.getCancelledBy(),
                r.getCancelReason());
    }

}
