package com.agenticrecon.ingest;

import com.agenticrecon.ledger.TradeEvent;
import com.agenticrecon.ledger.TradeSide;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * A single fill submitted over the API. Numbers are limited to what the ledger
 * columns hold, NUMERIC(38, 18). The share quantity is checked against the
 * profile's ledgerScale when it is recorded.
 *
 * {@code shares}, {@code price} and {@code notional} are always positive;
 * {@code side} says whether the fill bought or sold. Left out, it is BUY, so
 * senders written before sells existed keep working.
 */
public record TradeRequest(
        @NotBlank @Size(max = 100) String fillId,
        @NotBlank @Size(max = 100) String userId,
        @NotBlank @Pattern(regexp = TradeRequest.SYMBOL_PATTERN,
                message = "must be 1-20 upper-case letters, digits or dots, starting with a letter")
        String symbol,
        @Schema(description = "BUY or SELL. Left out: BUY.")
        TradeSide side,
        @NotNull @Positive @Digits(integer = 20, fraction = 18) BigDecimal shares,
        @NotNull @Positive @Digits(integer = 20, fraction = 18) BigDecimal price,
        @NotNull @Positive @Digits(integer = 20, fraction = 18) BigDecimal notional,
        @NotNull LocalDate tradeDate
) {

    public static final String SYMBOL_PATTERN = "^[A-Z][A-Z0-9.]{0,19}$";

    public TradeEvent toEvent(Long companyId) {
        TradeSide sideOrBuy = side;
        if (sideOrBuy == null) {
            sideOrBuy = TradeSide.BUY;
        }
        return new TradeEvent(companyId, fillId, userId, symbol, sideOrBuy, shares, price, notional, tradeDate);
    }

}
