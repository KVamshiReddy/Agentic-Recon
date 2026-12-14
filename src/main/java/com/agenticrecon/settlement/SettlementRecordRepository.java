package com.agenticrecon.settlement;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface SettlementRecordRepository extends JpaRepository<SettlementRecord, Long> {

    List<SettlementRecord> findByTradeDateOrderBySymbol(LocalDate tradeDate);

    boolean existsByTradeDate(LocalDate tradeDate);

    /**
     * A bulk delete runs immediately, before any pending inserts are flushed. A
     * derived deleteBy... would remove entities one by one at flush time, after
     * the replacement rows were inserted, and trip the (trade_date, symbol)
     * unique constraint.
     */
    @Modifying
    @Query("DELETE FROM SettlementRecord s WHERE s.tradeDate = :tradeDate")
    int deleteByTradeDate(@Param("tradeDate") LocalDate tradeDate);

}
