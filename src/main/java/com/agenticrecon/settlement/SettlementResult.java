package com.agenticrecon.settlement;

import java.time.LocalDate;
import java.util.List;

/**
 * @param recordsWritten  settlement rows now stored for the trade date
 * @param replaced        rows removed first because {@code replace=true} was given
 * @param injectedFaults  one line per deliberate discrepancy, e.g. "CRITICAL: MSFT +1.00"
 */
public record SettlementResult(
        LocalDate tradeDate,
        LocalDate settlementDate,
        SettlementSource source,
        int recordsWritten,
        int replaced,
        List<String> injectedFaults
) {
}
