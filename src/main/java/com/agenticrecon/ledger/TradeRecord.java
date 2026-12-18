package com.agenticrecon.ledger;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * The internal ledger row, at the precision of the profile's ledgerScale.
 *
 * Every quantity is BigDecimal. Binary floating point cannot represent 0.1
 * exactly, so double is never used for shares, prices or notionals.
 *
 * {@code shares} is always positive; {@link #side} says which way it moved the
 * position, and {@link #signedShares()} gives the effect on it. Rows are never
 * changed or deleted, except that a fill can be cancelled once (see
 * {@link LedgerService#cancel}): it then stays in the table, marked, and the
 * position sums leave it out.
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "trade_records")
public class TradeRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** The company this row belongs to. Every query filters by it. */
    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "fill_id", nullable = false)
    private String fillId;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "symbol", nullable = false)
    private String symbol;

    @Column(name = "shares", nullable = false, precision = 38, scale = 18)
    private BigDecimal shares;

    @Column(name = "price", nullable = false, precision = 38, scale = 18)
    private BigDecimal price;

    @Column(name = "notional", nullable = false, precision = 38, scale = 18)
    private BigDecimal notional;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "side", nullable = false)
    private TradeSide side = TradeSide.BUY;

    @Column(name = "trade_date", nullable = false)
    private LocalDate tradeDate;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    /** Null while the fill counts. */
    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    @Column(name = "cancelled_by")
    private String cancelledBy;

    @Column(name = "cancel_reason")
    private String cancelReason;

    /** The fill's effect on the position: plus for a buy, minus for a sell. */
    public BigDecimal signedShares() {
        if (side == TradeSide.SELL) {
            return shares.negate();
        }
        return shares;
    }

    public boolean isCancelled() {
        return cancelledAt != null;
    }

}
