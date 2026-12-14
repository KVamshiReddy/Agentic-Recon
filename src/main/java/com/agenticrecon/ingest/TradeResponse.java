package com.agenticrecon.ingest;

import com.agenticrecon.common.Decimals;
import com.agenticrecon.ledger.TradeRecord;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** A ledger row as the API exposes it. Quantities are plain decimal strings. */
public record TradeResponse(
        String fillId,
        String userId,
        String symbol,
        String shares,
        String price,
        String notional,
        LocalDate tradeDate,
        LocalDateTime createdAt
) {

    public static TradeResponse from(TradeRecord r) {
        return new TradeResponse(
                r.getFillId(),
                r.getUserId(),
                r.getSymbol(),
                Decimals.plain(r.getShares()),
                Decimals.plain(r.getPrice()),
                Decimals.plain(r.getNotional()),
                r.getTradeDate(),
                r.getCreatedAt());
    }

}
