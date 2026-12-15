package com.agenticrecon.ledger;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface TradeRecordRepository extends JpaRepository<TradeRecord, Long> {

    /** Idempotency guard, backed by the unique index on (company_id, fill_id, trade_date). */
    boolean existsByCompanyIdAndFillIdAndTradeDate(Long companyId, String fillId, LocalDate tradeDate);

    Page<TradeRecord> findByCompanyIdAndTradeDate(Long companyId, LocalDate tradeDate, Pageable pageable);

    long countByCompanyIdAndTradeDate(Long companyId, LocalDate tradeDate);

    Page<TradeRecord> findByCompanyIdAndTradeDateAndSymbol(Long companyId, LocalDate tradeDate, String symbol,
                                                          Pageable pageable);

    /**
     * Every symbol's position for a day in one query. Reading all positions in a
     * single statement gives reconciliation one consistent snapshot, rather than
     * one query per symbol taken at slightly different moments.
     */
    @Query("SELECT new com.agenticrecon.ledger.SymbolPosition(t.symbol, SUM(t.shares)) "
            + "FROM TradeRecord t WHERE t.companyId = :companyId AND t.tradeDate = :tradeDate "
            + "GROUP BY t.symbol ORDER BY t.symbol")
    List<SymbolPosition> sumPositionsByTradeDate(@Param("companyId") Long companyId,
                                                 @Param("tradeDate") LocalDate tradeDate);

}
