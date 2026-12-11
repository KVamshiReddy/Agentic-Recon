package com.agenticrecon.ledger;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * An inbound fill, before it becomes a ledger row.
 *
 * Kept as a separate type from {@link TradeRecord} so the ingestion edge
 * (simulator today, Kafka or a broker feed later) never hands the persistence
 * layer a half-built entity.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TradeEvent {

    private String fillId;
    private String userId;
    private String symbol;
    private BigDecimal shares;
    private BigDecimal price;
    private BigDecimal notional;
    private LocalDate tradeDate;

}
