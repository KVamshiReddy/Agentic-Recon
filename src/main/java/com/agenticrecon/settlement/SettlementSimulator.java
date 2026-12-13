package com.agenticrecon.settlement;

import com.agenticrecon.ledger.TradeRecordRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Stands in for the clearing house.
 *
 * Aggregates the day's ledger positions per symbol at 8dp, then rounds to 2dp
 * HALF_UP, which is what a settlement file does. That truncation is the
 * deliberate and only source of rounding breaks in the system.
 *
 * Replace this with a real settlement-file importer and nothing downstream
 * needs to change.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SettlementSimulator {

    private final TradeRecordRepository tradeRecordRepository;
    private final SettlementRecordRepository settlementRecordRepository;

    @Transactional
    public SettlementResult generateSettlementRecords(LocalDate settlementDate) {
        log.info("Generating settlement records for {}", settlementDate);

        List<String> symbols = tradeRecordRepository.findDistinctSymbolsByTradeDate(settlementDate);

        if (symbols.isEmpty()) {
            log.warn("No ledger activity on {} - nothing to settle", settlementDate);
            return SettlementResult.builder()
                    .settlementDate(settlementDate)
                    .symbolsProcessed(0)
                    .symbolsSkipped(0)
                    .message("No trades found for this date")
                    .build();
        }

        log.info("Settling {} symbols for {}", symbols.size(), settlementDate);

        int processed = 0;
        int skipped = 0;

        for (String symbol : symbols) {
            if (settlementRecordRepository.existsBySymbolAndSettlementDate(symbol, settlementDate)) {
                log.warn("Settlement record already present - skipping: symbol={} date={}",
                        symbol, settlementDate);
                skipped++;
                continue;
            }

            BigDecimal internalPosition = tradeRecordRepository
                    .sumSharesBySymbolAndTradeDate(symbol, settlementDate);

            BigDecimal settledShares = internalPosition.setScale(2, RoundingMode.HALF_UP);

            log.info("symbol={} internal(8dp)={} settled(2dp)={} roundedAway={}",
                    symbol, internalPosition, settledShares,
                    internalPosition.subtract(settledShares));

            settlementRecordRepository.save(SettlementRecord.builder()
                    .symbol(symbol)
                    .settledShares(settledShares)
                    .settlementDate(settlementDate)
                    .build());

            processed++;
        }

        log.info("Settlement generation complete - processed={} skipped={}", processed, skipped);

        return SettlementResult.builder()
                .settlementDate(settlementDate)
                .symbolsProcessed(processed)
                .symbolsSkipped(skipped)
                .message("Settlement generation complete")
                .build();
    }

    public Optional<SettlementRecord> getSettlementRecord(String symbol, LocalDate date) {
        return settlementRecordRepository.findBySymbolAndSettlementDate(symbol, date);
    }

}
