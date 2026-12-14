package com.agenticrecon.ledger;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface TradeRecordRepository extends JpaRepository<TradeRecord, Long> {

    /** Idempotency guard, backed by the unique index on (fill_id, trade_date). */
    boolean existsByFillIdAndTradeDate(String fillId, LocalDate tradeDate);

    Page<TradeRecord> findByTradeDate(LocalDate tradeDate, Pageable pageable);

    long countByTradeDate(LocalDate tradeDate);

    Page<TradeRecord> findByTradeDateAndSymbol(LocalDate tradeDate, String symbol, Pageable pageable);

    /**
     * Every symbol's position for a day in one query. Reading all positions in a
     * single statement gives reconciliation one consistent snapshot, rather than
     * one query per symbol taken at slightly different moments.
     */
    @Query("SELECT new com.agenticrecon.ledger.SymbolPosition(t.symbol, SUM(t.shares)) "
            + "FROM TradeRecord t WHERE t.tradeDate = :tradeDate "
            + "GROUP BY t.symbol ORDER BY t.symbol")
    List<SymbolPosition> sumPositionsByTradeDate(@Param("tradeDate") LocalDate tradeDate);

}
