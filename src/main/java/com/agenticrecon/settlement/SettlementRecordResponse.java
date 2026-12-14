package com.agenticrecon.settlement;

import com.agenticrecon.common.Decimals;

import java.time.LocalDate;

public record SettlementRecordResponse(
        String symbol,
        String settledShares,
        LocalDate tradeDate,
        LocalDate settlementDate,
        SettlementSource source
) {

    public static SettlementRecordResponse from(SettlementRecord r) {
        return new SettlementRecordResponse(
                r.getSymbol(),
                Decimals.plain(r.getSettledShares()),
                r.getTradeDate(),
                r.getSettlementDate(),
                r.getSource());
    }

}
