package com.agenticrecon.settlement;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface SettlementRecordRepository extends JpaRepository<SettlementRecord, Long> {

    List<SettlementRecord> findByCompanyIdAndTradeDateOrderBySymbol(Long companyId, LocalDate tradeDate);

    Optional<SettlementRecord> findByCompanyIdAndTradeDateAndSymbol(Long companyId, LocalDate tradeDate,
                                                                    String symbol);

    long countByCompanyIdAndTradeDate(Long companyId, LocalDate tradeDate);

    boolean existsByCompanyIdAndTradeDate(Long companyId, LocalDate tradeDate);

    boolean existsByCompanyIdAndTradeDateAndCreatedAtAfter(Long companyId, LocalDate tradeDate, LocalDateTime after);

    /**
     * A bulk delete runs immediately, before any pending inserts are flushed. A
     * derived deleteBy... would remove entities one by one at flush time, after
     * the replacement rows were inserted, and trip the (trade_date, symbol)
     * unique constraint.
     */
    @Modifying
    @Query("DELETE FROM SettlementRecord s WHERE s.companyId = :companyId AND s.tradeDate = :tradeDate")
    int deleteByCompanyIdAndTradeDate(@Param("companyId") Long companyId, @Param("tradeDate") LocalDate tradeDate);

}
