package com.agenticrecon.ledger;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface TradeRecordRepository extends JpaRepository<TradeRecord, Long> {

    /** Idempotency guard, backed by the unique index on (company_id, fill_id, trade_date). */
    boolean existsByCompanyIdAndFillIdAndTradeDate(Long companyId, String fillId, LocalDate tradeDate);

    Page<TradeRecord> findByCompanyIdAndTradeDate(Long companyId, LocalDate tradeDate, Pageable pageable);

    boolean existsByCompanyIdAndTradeDateAndCreatedAtAfter(Long companyId, LocalDate tradeDate, LocalDateTime after);

    boolean existsByCompanyIdAndTradeDateAndCancelledAtAfter(Long companyId, LocalDate tradeDate, LocalDateTime after);

    long countByCompanyIdAndTradeDate(Long companyId, LocalDate tradeDate);

    Page<TradeRecord> findByCompanyIdAndTradeDateAndSymbol(Long companyId, LocalDate tradeDate, String symbol,
                                                          Pageable pageable);

    Optional<TradeRecord> findByCompanyIdAndFillIdAndTradeDate(Long companyId, String fillId, LocalDate tradeDate);

    /**
     * Every symbol's position for a day in one query: buys minus sells, leaving
     * out cancelled fills. Reading all positions in a single statement gives
     * reconciliation one consistent snapshot, rather than one query per symbol
     * taken at slightly different moments. A symbol whose fills were all
     * cancelled is not listed.
     */
    @Query("SELECT new com.agenticrecon.ledger.SymbolPosition(t.symbol, "
            + "SUM(CASE WHEN t.side = com.agenticrecon.ledger.TradeSide.SELL THEN 0 - t.shares ELSE t.shares END)) "
            + "FROM TradeRecord t WHERE t.companyId = :companyId AND t.tradeDate = :tradeDate "
            + "AND t.cancelledAt IS NULL "
            + "GROUP BY t.symbol ORDER BY t.symbol")
    List<SymbolPosition> sumPositionsByTradeDate(@Param("companyId") Long companyId,
                                                 @Param("tradeDate") LocalDate tradeDate);

    /**
     * Cancels a fill that is not cancelled yet, in one statement, so two cancels
     * at the same moment can't both succeed.
     *
     * @return 1 if it was cancelled now, 0 if it already was
     */
    @Modifying
    @Transactional
    @Query("UPDATE TradeRecord t SET t.cancelledAt = :at, t.cancelledBy = :by, t.cancelReason = :reason "
            + "WHERE t.id = :id AND t.cancelledAt IS NULL")
    int cancel(@Param("id") Long id, @Param("at") LocalDateTime at, @Param("by") String by,
               @Param("reason") String reason);

}
