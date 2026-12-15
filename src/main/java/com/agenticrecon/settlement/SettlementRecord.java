package com.agenticrecon.settlement;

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
 * The clearing house view of a position: one row per symbol per trade date, at
 * the precision of the profile's settlementScale.
 *
 * Keyed by trade date, the date reconciliation works on. settlement_date is T+1
 * and is kept for reporting; keying on it would make Friday, Saturday and Sunday
 * all collide on Monday.
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "settlement_records")
public class SettlementRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** The company this row belongs to. Every query filters by it. */
    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "trade_date", nullable = false)
    private LocalDate tradeDate;

    @Column(name = "settlement_date", nullable = false)
    private LocalDate settlementDate;

    @Column(name = "symbol", nullable = false)
    private String symbol;

    @Column(name = "settled_shares", nullable = false, precision = 38, scale = 18)
    private BigDecimal settledShares;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false)
    private SettlementSource source;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

}
