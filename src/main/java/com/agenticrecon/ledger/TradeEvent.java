package com.agenticrecon.ledger;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * An inbound fill, before it becomes a ledger row.
 *
 * This is the ingestion seam: today the REST API and the simulator build these
 * and call {@link LedgerService#record(TradeEvent)}. A message consumer (Kafka or
 * a broker feed) would deserialise into this same type and make the same call,
 * and the duplicate check in LedgerService already makes redelivery safe.
 */
public record TradeEvent(
        Long companyId,
        String fillId,
        String userId,
        String symbol,
        TradeSide side,
        BigDecimal shares,
        BigDecimal price,
        BigDecimal notional,
        LocalDate tradeDate
) {
}
