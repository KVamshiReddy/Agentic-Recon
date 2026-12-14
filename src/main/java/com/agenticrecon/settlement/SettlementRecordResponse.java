package com.agenticrecon.settlement;

import com.agenticrecon.common.Decimals;
import com.agenticrecon.profile.ReconciliationProfile;

import java.time.LocalDate;

public record SettlementRecordResponse(
        String symbol,
        String settledShares,
        LocalDate tradeDate,
        LocalDate settlementDate,
        SettlementSource source
) {

    public static SettlementRecordResponse from(SettlementRecord r, ReconciliationProfile profile) {
        return new SettlementRecordResponse(
                r.getSymbol(),
                Decimals.format(r.getSettledShares(), profile.getSettlementScale()),
                r.getTradeDate(),
                r.getSettlementDate(),
                r.getSource());
    }

}
