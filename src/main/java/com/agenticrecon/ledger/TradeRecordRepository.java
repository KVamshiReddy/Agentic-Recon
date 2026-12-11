package com.agenticrecon.ledger;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Repository
public interface TradeRecordRepository extends JpaRepository<TradeRecord, Long> {

    /** Idempotency guard — O(1) via the unique index on (fill_id, trade_date). */
    boolean existsByFillIdAndTradeDate(String fillId, LocalDate tradeDate);

    List<TradeRecord> findBySymbolAndTradeDate(String symbol, LocalDate tradeDate);

    /** The internal position for one symbol on one day, at full precision. */
    @Query("SELECT COALESCE(SUM(t.shares), 0) FROM TradeRecord t "
            + "WHERE t.symbol = :symbol AND t.tradeDate = :tradeDate")
    BigDecimal sumSharesBySymbolAndTradeDate(
            @Param("symbol") String symbol,
            @Param("tradeDate") LocalDate tradeDate
    );

    @Query("SELECT DISTINCT t.symbol FROM TradeRecord t WHERE t.tradeDate = :tradeDate")
    List<String> findDistinctSymbolsByTradeDate(@Param("tradeDate") LocalDate tradeDate);

}
