package com.agenticrecon.settlement;

import com.agenticrecon.audit.AuditService;
import com.agenticrecon.common.Decimals;
import com.agenticrecon.common.TradingCalendar;
import com.agenticrecon.common.error.BadRequestException;
import com.agenticrecon.common.error.ConflictException;
import com.agenticrecon.ledger.SymbolPosition;
import com.agenticrecon.ledger.TradeRecordRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Loads the clearing house's view of a trade date: either simulated from the
 * ledger, or from an uploaded settlement file.
 *
 * A settlement for a trade date is loaded once. Loading it again requires
 * {@code replace=true}, which swaps the whole set in one transaction: a
 * settlement file is the complete picture for its date, never a partial update.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SettlementService {

    static final BigDecimal TOLERANCE_SHIFT = new BigDecimal("0.05");
    static final BigDecimal CRITICAL_SHIFT = new BigDecimal("1.00");
    static final BigDecimal PHANTOM_SHARES = new BigDecimal("10.00");
    static final List<String> PHANTOM_SYMBOLS = List.of("ADBE", "CRM", "IBM", "ORCL", "PYPL");

    private final SettlementRecordRepository settlementRecordRepository;
    private final TradeRecordRepository tradeRecordRepository;
    private final TradingCalendar calendar;
    private final AuditService auditService;

    /**
     * Simulates the clearing house: each symbol's ledger position, rounded to 2dp
     * HALF_UP. Without faults, that rounding is the only source of breaks.
     */
    @Transactional
    public SettlementResult generate(LocalDate tradeDate, boolean replace, FaultPlan faults) {
        LocalDate settlementDate = calendar.settlementDateFor(tradeDate);
        List<SymbolPosition> positions = tradeRecordRepository.sumPositionsByTradeDate(tradeDate);

        if (positions.isEmpty()) {
            throw new BadRequestException("No ledger trades on " + tradeDate
                    + ". Record or simulate trades before generating settlement.");
        }
        if (faults.ledgerSymbolsNeeded() > positions.size()) {
            throw new BadRequestException("missing + tolerance + critical is "
                    + faults.ledgerSymbolsNeeded() + " but only " + positions.size()
                    + " symbols traded on " + tradeDate);
        }

        Set<String> traded = positions.stream().map(SymbolPosition::symbol).collect(Collectors.toSet());
        List<String> phantomCandidates = PHANTOM_SYMBOLS.stream().filter(s -> !traded.contains(s)).toList();
        if (faults.phantom() > phantomCandidates.size()) {
            throw new BadRequestException("phantom can be at most " + phantomCandidates.size());
        }

        int replaced = clearExisting(tradeDate, replace);

        List<SettlementRecord> records = new ArrayList<>();
        List<String> injected = new ArrayList<>();

        for (int i = 0; i < positions.size(); i++) {
            SymbolPosition position = positions.get(i);
            BigDecimal settled = position.shares().setScale(Decimals.SETTLEMENT_SCALE, RoundingMode.HALF_UP);

            if (i < faults.missing()) {
                injected.add("MISSING_SETTLEMENT: " + position.symbol() + " left out");
                continue;
            }
            if (i < faults.missing() + faults.tolerance()) {
                settled = settled.add(TOLERANCE_SHIFT);
                injected.add("TOLERANCE_EXCEEDED: " + position.symbol() + " +" + TOLERANCE_SHIFT);
            } else if (i < faults.ledgerSymbolsNeeded()) {
                settled = settled.add(CRITICAL_SHIFT);
                injected.add("CRITICAL: " + position.symbol() + " +" + CRITICAL_SHIFT);
            }
            records.add(record(tradeDate, settlementDate, position.symbol(), settled, SettlementSource.SIMULATED));
        }

        for (String symbol : phantomCandidates.subList(0, faults.phantom())) {
            records.add(record(tradeDate, settlementDate, symbol, PHANTOM_SHARES, SettlementSource.SIMULATED));
            injected.add("MISSING_INTERNAL: " + symbol + " " + PHANTOM_SHARES + " never traded");
        }

        settlementRecordRepository.saveAll(records);

        String detail = "generated " + records.size() + " records for trade date " + tradeDate
                + (injected.isEmpty() ? "" : "; faults: " + String.join("; ", injected));
        auditService.record(AuditService.ENTITY_SETTLEMENT, tradeDate.toString(),
                replace && replaced > 0 ? "REPLACED" : "GENERATED", AuditService.SYSTEM_ACTOR, detail);

        log.info("Settlement generated: tradeDate={} records={} faults={}", tradeDate, records.size(), injected);
        return new SettlementResult(tradeDate, settlementDate, SettlementSource.SIMULATED,
                records.size(), replaced, injected);
    }

    @Transactional
    public SettlementResult upload(LocalDate tradeDate, boolean replace, MultipartFile file, String actor) {
        LocalDate settlementDate = calendar.settlementDateFor(tradeDate);

        if (file == null || file.isEmpty()) {
            throw new BadRequestException("Upload a non-empty CSV file in the 'file' part");
        }

        List<SettlementCsvParser.Row> rows;
        try {
            rows = SettlementCsvParser.parse(file.getInputStream());
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read uploaded settlement file", e);
        }

        int replaced = clearExisting(tradeDate, replace);

        List<SettlementRecord> records = rows.stream()
                .map(row -> record(tradeDate, settlementDate, row.symbol(), row.settledShares(), SettlementSource.FILE))
                .toList();
        settlementRecordRepository.saveAll(records);

        auditService.record(AuditService.ENTITY_SETTLEMENT, tradeDate.toString(),
                replace && replaced > 0 ? "REPLACED" : "UPLOADED", actor,
                "loaded " + records.size() + " records from '" + file.getOriginalFilename() + "'");

        log.info("Settlement uploaded: tradeDate={} records={} file={}",
                tradeDate, records.size(), file.getOriginalFilename());
        return new SettlementResult(tradeDate, settlementDate, SettlementSource.FILE,
                records.size(), replaced, List.of());
    }

    public List<SettlementRecord> forTradeDate(LocalDate tradeDate) {
        return settlementRecordRepository.findByTradeDateOrderBySymbol(tradeDate);
    }

    private int clearExisting(LocalDate tradeDate, boolean replace) {
        if (!settlementRecordRepository.existsByTradeDate(tradeDate)) {
            return 0;
        }
        if (!replace) {
            throw new ConflictException("Settlement for " + tradeDate
                    + " is already loaded. Pass replace=true to overwrite it.");
        }
        return settlementRecordRepository.deleteByTradeDate(tradeDate);
    }

    private SettlementRecord record(LocalDate tradeDate, LocalDate settlementDate, String symbol,
                                    BigDecimal settledShares, SettlementSource source) {
        return SettlementRecord.builder()
                .tradeDate(tradeDate)
                .settlementDate(settlementDate)
                .symbol(symbol)
                .settledShares(settledShares)
                .source(source)
                .createdAt(calendar.now())
                .build();
    }

}
