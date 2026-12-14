package com.agenticrecon.ingest;

import com.agenticrecon.ledger.TradeEvent;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A single fill submitted over the API. Decimals are limited to the ledger's NUMERIC(18,8). */
public record TradeRequest(
        @NotBlank @Size(max = 100) String fillId,
        @NotBlank @Size(max = 100) String userId,
        @NotBlank @Pattern(regexp = TradeRequest.SYMBOL_PATTERN,
                message = "must be 1-20 upper-case letters, digits or dots, starting with a letter")
        String symbol,
        @NotNull @Positive @Digits(integer = 10, fraction = 8) BigDecimal shares,
        @NotNull @Positive @Digits(integer = 10, fraction = 8) BigDecimal price,
        @NotNull @Positive @Digits(integer = 10, fraction = 8) BigDecimal notional,
        @NotNull LocalDate tradeDate
) {

    public static final String SYMBOL_PATTERN = "^[A-Z][A-Z0-9.]{0,19}$";

    public TradeEvent toEvent() {
        return new TradeEvent(fillId, userId, symbol, shares, price, notional, tradeDate);
    }

}
