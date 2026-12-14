package com.agenticrecon.ingest;

import com.agenticrecon.common.Decimals;
import com.agenticrecon.ledger.TradeRecord;
import com.agenticrecon.profile.ReconciliationProfile;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** A ledger row as the API exposes it. Numbers are plain decimal strings, at the ledger precision. */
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

    public static TradeResponse from(TradeRecord r, ReconciliationProfile profile) {
        int scale = profile.getLedgerScale();
        return new TradeResponse(
                r.getFillId(),
                r.getUserId(),
                r.getSymbol(),
                Decimals.format(r.getShares(), scale),
                Decimals.format(r.getPrice(), scale),
                Decimals.format(r.getNotional(), scale),
                r.getTradeDate(),
                r.getCreatedAt());
    }

}
