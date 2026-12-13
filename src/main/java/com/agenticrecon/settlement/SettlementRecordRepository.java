package com.agenticrecon.settlement;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface SettlementRecordRepository extends JpaRepository<SettlementRecord, Long> {

    Optional<SettlementRecord> findBySymbolAndSettlementDate(String symbol, LocalDate settlementDate);

    List<SettlementRecord> findBySettlementDate(LocalDate settlementDate);

    boolean existsBySymbolAndSettlementDate(String symbol, LocalDate settlementDate);

}
