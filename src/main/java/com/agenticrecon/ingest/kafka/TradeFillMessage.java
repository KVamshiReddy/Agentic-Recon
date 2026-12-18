package com.agenticrecon.ingest.kafka;

import com.agenticrecon.ingest.TradeRequest;
import com.agenticrecon.ledger.TradeSide;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One fill as it arrives on the Kafka topic, in JSON.
 *
 * Over HTTP the company comes from whoever is signed in. A message has no
 * sign-in, so it names its company by code (the code shown in the admin
 * screens, e.g. "ACME"), never by the internal database id.
 *
 * Producers should send the numbers as strings ("0.26392188"): some JSON
 * libraries read numbers into doubles and lose decimal places. Plain JSON
 * numbers are accepted too.
 *
 * {@code type} is FILL (or left out) for a new fill, with {@code side} BUY or
 * SELL (left out: BUY). It is CANCEL to cancel an earlier fill: then only
 * companyCode, fillId, tradeDate and a {@code reason} are needed.
 */
public record TradeFillMessage(
        String type,
        String companyCode,
        String fillId,
        String userId,
        String symbol,
        TradeSide side,
        BigDecimal shares,
        BigDecimal price,
        BigDecimal notional,
        LocalDate tradeDate,
        String reason
) {

    public static final String TYPE_FILL = "FILL";
    public static final String TYPE_CANCEL = "CANCEL";

    public boolean isCancel() {
        return TYPE_CANCEL.equals(type);
    }

    /** The same request the REST API takes, so both paths share one set of validation rules. */
    public TradeRequest toRequest() {
        return new TradeRequest(fillId, userId, symbol, side, shares, price, notional, tradeDate);
    }

}
