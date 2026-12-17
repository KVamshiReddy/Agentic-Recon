package com.agenticrecon.settlement;

import com.agenticrecon.audit.AuditService;
import com.agenticrecon.common.TradingCalendar;
import com.agenticrecon.common.error.BadRequestException;
import com.agenticrecon.common.error.ConflictException;
import com.agenticrecon.ledger.SymbolPosition;
import com.agenticrecon.ledger.TradeRecordRepository;
import com.agenticrecon.profile.ProfileService;
import com.agenticrecon.profile.ReconciliationProfile;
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
import java.util.HashSet;
import java.util.List;
import java.util.Set;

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

    /** Quantity settled for a symbol the ledger never traded (MISSING_INTERNAL fault). */
    static final BigDecimal PHANTOM_SHARES = new BigDecimal("10");
    static final List<String> PHANTOM_SYMBOLS = List.of("ADBE", "CRM", "IBM", "ORCL", "PYPL");

    /** Positions shown in a preview. */
    static final int PREVIEW_ROWS = 10;

    private final SettlementRecordRepository settlementRecordRepository;
    private final TradeRecordRepository tradeRecordRepository;
    private final TradingCalendar calendar;
    private final AuditService auditService;
    private final ProfileService profileService;
    private final ColumnMappingService columnMappingService;

    /**
     * Simulates the clearing house: each symbol's ledger position, rounded to the
     * profile's settlementScale with its settlementRounding (for example 2dp
     * HALF_UP). Without faults, that rounding is the only source of breaks.
     */
    @Transactional
    public SettlementResult generate(Long companyId, LocalDate tradeDate, boolean replace, FaultPlan faults,
                                     String actor) {
        LocalDate settlementDate = calendar.settlementDateFor(tradeDate);
        ReconciliationProfile profile = profileService.current(companyId);
        int settlementScale = profile.getSettlementScale();
        BigDecimal toleranceShift = toleranceShift(profile);
        BigDecimal criticalShift = criticalShift(profile);
        if (faults.tolerance() > 0 && toleranceShift == null) {
            throw new BadRequestException("A TOLERANCE_EXCEEDED fault cannot be injected with this profile: no "
                    + settlementScale + "-decimal shift lands between the rounding and critical thresholds");
        }

        List<SymbolPosition> positions = tradeRecordRepository.sumPositionsByTradeDate(companyId, tradeDate);

        if (positions.isEmpty()) {
            throw new BadRequestException("No ledger trades on " + tradeDate
                    + ". Record or simulate trades before generating settlement.");
        }
        if (faults.ledgerSymbolsNeeded() > positions.size()) {
            throw new BadRequestException("missing + tolerance + critical is "
                    + faults.ledgerSymbolsNeeded() + " but only " + positions.size()
                    + " symbols traded on " + tradeDate);
        }

        Set<String> traded = new HashSet<>();
        for (SymbolPosition position : positions) {
            traded.add(position.symbol());
        }
        List<String> phantomCandidates = new ArrayList<>();
        for (String symbol : PHANTOM_SYMBOLS) {
            if (!traded.contains(symbol)) {
                phantomCandidates.add(symbol);
            }
        }
        if (faults.phantom() > phantomCandidates.size()) {
            throw new BadRequestException("phantom can be at most " + phantomCandidates.size());
        }

        int replaced = clearExisting(companyId, tradeDate, replace);

        List<SettlementRecord> records = new ArrayList<>();
        List<String> injected = new ArrayList<>();

        for (int i = 0; i < positions.size(); i++) {
            SymbolPosition position = positions.get(i);
            BigDecimal settled = position.shares().setScale(settlementScale, profile.getSettlementRounding());

            if (i < faults.missing()) {
                injected.add("MISSING_SETTLEMENT: " + position.symbol() + " left out");
                continue;
            }
            if (i < faults.missing() + faults.tolerance()) {
                settled = settled.add(toleranceShift);
                injected.add("TOLERANCE_EXCEEDED: " + position.symbol() + " +" + toleranceShift.toPlainString());
            } else if (i < faults.ledgerSymbolsNeeded()) {
                settled = settled.add(criticalShift);
                injected.add("CRITICAL: " + position.symbol() + " +" + criticalShift.toPlainString());
            }
            records.add(record(companyId, tradeDate, settlementDate, position.symbol(), settled,
                    SettlementSource.SIMULATED));
        }

        BigDecimal phantomShares = PHANTOM_SHARES.setScale(settlementScale);
        for (String symbol : phantomCandidates.subList(0, faults.phantom())) {
            records.add(record(companyId, tradeDate, settlementDate, symbol, phantomShares,
                    SettlementSource.SIMULATED));
            injected.add("MISSING_INTERNAL: " + symbol + " " + phantomShares.toPlainString() + " never traded");
        }

        settlementRecordRepository.saveAll(records);

        String detail = "generated " + records.size() + " records for trade date " + tradeDate
                + (injected.isEmpty() ? "" : "; faults: " + String.join("; ", injected));
        String action = "GENERATED";
        if (replace && replaced > 0) {
            action = "REPLACED";
        }
        auditService.record(companyId, AuditService.ENTITY_SETTLEMENT, tradeDate.toString(), action, actor, detail);

        log.info("Settlement generated: tradeDate={} records={} faults={}", tradeDate, records.size(), injected);
        return new SettlementResult(tradeDate, settlementDate, SettlementSource.SIMULATED,
                records.size(), replaced, injected);
    }

    /**
     * Shows what a settlement file would load, without saving anything: the
     * columns it would be read with (saved, recognised, or suggested by the
     * AI), a sample of the positions and every invalid line.
     *
     * Not transactional: it saves nothing, and an AI call can take seconds.
     *
     * @param chosen columns picked by a person; null to find them
     */
    public SettlementPreviewResponse preview(Long companyId, LocalDate tradeDate, MultipartFile file,
                                             ColumnMapping chosen) {
        byte[] content = contentOf(file);
        CsvTable table = CsvReader.read(content);

        ColumnMappingService.Found found;
        if (chosen != null) {
            found = new ColumnMappingService.Found(chosen, MappingSource.MANUAL, null);
        } else {
            found = columnMappingService.suggest(companyId, table);
        }

        ColumnMapping mapping = found.mapping();
        List<String> errors = new ArrayList<>();
        List<SettlementPreviewResponse.PreviewRow> sample = new ArrayList<>();
        int validRows = 0;
        int errorCount = 0;

        if (mapping != null && !mapping.problems(table).isEmpty()) {
            errors.addAll(mapping.problems(table));
            errorCount = errors.size();
            mapping = null;
        }
        if (mapping != null) {
            int settlementScale = profileService.current(companyId).getSettlementScale();
            SettlementCsvParser.Validation validation =
                    SettlementCsvParser.validate(table, mapping, settlementScale, tradeDate);
            validRows = validation.rows().size();
            errorCount = validation.errors().size();
            for (int i = 0; i < validation.errors().size() && i < SettlementCsvParser.MAX_REPORTED_ERRORS; i++) {
                errors.add(validation.errors().get(i));
            }
            for (int i = 0; i < validation.rows().size() && i < PREVIEW_ROWS; i++) {
                SettlementCsvParser.Row row = validation.rows().get(i);
                sample.add(new SettlementPreviewResponse.PreviewRow(validation.lines().get(i), row.symbol(),
                        row.settledShares().toPlainString()));
            }
        }

        boolean ready = mapping != null && errorCount == 0 && validRows > 0;
        return new SettlementPreviewResponse(tradeDate, file.getOriginalFilename(), KnownColumns.sha256(content),
                table.header(), mapping, found.source(), found.note(), table.rows().size(), validRows, sample,
                errorCount, errors, ready);
    }

    /**
     * Loads a settlement file.
     *
     * @param chosen       the columns a person confirmed on the preview; null to use a saved mapping
     *                     or recognised column names (the AI is never asked here)
     * @param suggestedBy  where the confirmed columns came from, for the record (AI, MANUAL, ...)
     * @param expectedHash the preview's fileHash; if given, a different file is refused
     */
    @Transactional
    public SettlementResult upload(Long companyId, LocalDate tradeDate, boolean replace, MultipartFile file,
                                   ColumnMapping chosen, MappingSource suggestedBy, String expectedHash,
                                   String actor) {
        LocalDate settlementDate = calendar.settlementDateFor(tradeDate);
        byte[] content = contentOf(file);

        if (expectedHash != null && !expectedHash.isBlank()
                && !expectedHash.strip().equalsIgnoreCase(KnownColumns.sha256(content))) {
            throw new ConflictException("This is not the file that was previewed. Preview it again before loading it.");
        }

        CsvTable table = CsvReader.read(content);
        ColumnMapping mapping = chosen;
        if (mapping == null) {
            ColumnMappingService.Found found = columnMappingService.withoutAi(companyId, table);
            if (found.mapping() == null) {
                throw new BadRequestException(found.note());
            }
            mapping = found.mapping();
        } else {
            List<String> problems = mapping.problems(table);
            if (!problems.isEmpty()) {
                throw new BadRequestException("The chosen columns don't fit the file", problems);
            }
        }

        SettlementCsvParser.Validation validation = SettlementCsvParser.validate(table, mapping,
                profileService.current(companyId).getSettlementScale(), tradeDate);
        SettlementCsvParser.throwIfInvalid(validation);
        List<SettlementCsvParser.Row> rows = validation.rows();

        if (chosen != null) {
            MappingSource source = suggestedBy;
            if (source == null || source == MappingSource.NONE || source == MappingSource.KNOWN_NAMES) {
                source = MappingSource.MANUAL;
            }
            columnMappingService.remember(companyId, table, mapping, source, actor);
        }

        int replaced = clearExisting(companyId, tradeDate, replace);

        List<SettlementRecord> records = new ArrayList<>();
        for (SettlementCsvParser.Row row : rows) {
            records.add(record(companyId, tradeDate, settlementDate, row.symbol(), row.settledShares(),
                    SettlementSource.FILE));
        }
        settlementRecordRepository.saveAll(records);

        String action = "UPLOADED";
        if (replace && replaced > 0) {
            action = "REPLACED";
        }
        auditService.record(companyId, AuditService.ENTITY_SETTLEMENT, tradeDate.toString(), action, actor,
                "loaded " + records.size() + " records from '" + file.getOriginalFilename() + "', columns "
                        + mapping.describe());

        log.info("Settlement uploaded: tradeDate={} records={} file={}",
                tradeDate, records.size(), file.getOriginalFilename());
        return new SettlementResult(tradeDate, settlementDate, SettlementSource.FILE,
                records.size(), replaced, List.of());
    }

    private static byte[] contentOf(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("Upload a non-empty CSV file in the 'file' part");
        }
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read uploaded settlement file", e);
        }
    }

    public List<SettlementRecord> forTradeDate(Long companyId, LocalDate tradeDate) {
        return settlementRecordRepository.findByCompanyIdAndTradeDateOrderBySymbol(companyId, tradeDate);
    }

    /**
     * The amount added to a settled quantity to make a TOLERANCE_EXCEEDED break:
     * halfway between the two thresholds, at the settlement precision. Null when
     * the settlement precision is too coarse to land between them.
     *
     * The leftover from rounding is added on top of the shift, so the margin on
     * each side must cover it. Rounding to the nearest (HALF_UP, HALF_DOWN,
     * HALF_EVEN) leaves at most half a unit of the last settled decimal place;
     * the other rules (DOWN, UP, FLOOR, CEILING) can leave almost a whole unit.
     */
    private static BigDecimal toleranceShift(ReconciliationProfile profile) {
        BigDecimal rounding = profile.getRoundingThreshold();
        BigDecimal critical = profile.getCriticalThreshold();
        BigDecimal halfway = rounding.add(critical).divide(BigDecimal.valueOf(2));
        BigDecimal shift = halfway.setScale(profile.getSettlementScale(), RoundingMode.HALF_UP);

        BigDecimal maxRoundingLeftover = BigDecimal.ONE.movePointLeft(profile.getSettlementScale());
        RoundingMode rule = profile.getSettlementRounding();
        if (rule == RoundingMode.HALF_UP || rule == RoundingMode.HALF_DOWN
                || rule == RoundingMode.HALF_EVEN) {
            maxRoundingLeftover = new BigDecimal("0.5").movePointLeft(profile.getSettlementScale());
        }
        BigDecimal smallest = shift.subtract(maxRoundingLeftover);
        BigDecimal largest = shift.add(maxRoundingLeftover);
        if (smallest.compareTo(rounding) <= 0 || largest.compareTo(critical) > 0) {
            return null;
        }
        return shift;
    }

    /** The amount added to make a CRITICAL break: ten times the critical threshold, at the settlement precision. */
    private static BigDecimal criticalShift(ReconciliationProfile profile) {
        BigDecimal shift = profile.getCriticalThreshold().multiply(BigDecimal.TEN);
        return shift.setScale(profile.getSettlementScale(), RoundingMode.UP);
    }

    private int clearExisting(Long companyId, LocalDate tradeDate, boolean replace) {
        if (!settlementRecordRepository.existsByCompanyIdAndTradeDate(companyId, tradeDate)) {
            return 0;
        }
        if (!replace) {
            throw new ConflictException("Settlement for " + tradeDate
                    + " is already loaded. Pass replace=true to overwrite it.");
        }
        return settlementRecordRepository.deleteByCompanyIdAndTradeDate(companyId, tradeDate);
    }

    private SettlementRecord record(Long companyId, LocalDate tradeDate, LocalDate settlementDate, String symbol,
                                    BigDecimal settledShares, SettlementSource source) {
        return SettlementRecord.builder()
                .companyId(companyId)
                .tradeDate(tradeDate)
                .settlementDate(settlementDate)
                .symbol(symbol)
                .settledShares(settledShares)
                .source(source)
                .createdAt(calendar.now())
                .build();
    }

}
