package com.agenticrecon.settlement;

import com.agenticrecon.audit.AuditService;
import com.agenticrecon.common.TradingCalendar;
import com.agenticrecon.connections.ConnectionsService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * Finds the column mapping for a settlement file, cheapest and surest first:
 *
 * <ol>
 *   <li>SAVED: someone confirmed one for a file with the same header</li>
 *   <li>KNOWN_NAMES: the column names are recognised ({@link KnownColumns})</li>
 *   <li>AI: the {@link ColumnSuggester} suggests one (only when the server has AI and the company allows it)</li>
 *   <li>NONE: a person chooses the columns</li>
 * </ol>
 *
 * and remembers the mappings people confirm.
 */
@Service
@RequiredArgsConstructor
public class ColumnMappingService {

    /**
     * @param mapping the columns, or null for NONE
     * @param source  where they came from
     * @param note    a sentence for the person checking it
     */
    public record Found(ColumnMapping mapping, MappingSource source, String note) {
    }

    private final SavedColumnMappingRepository repository;
    private final ColumnSuggester suggester;
    private final ConnectionsService connectionsService;
    private final AuditService auditService;
    private final TradingCalendar calendar;

    /** Saved or recognised mappings only: never asks the AI. Used when a file is loaded without a preview. */
    public Found withoutAi(Long companyId, CsvTable table) {
        Found saved = saved(companyId, table);
        if (saved != null) {
            return saved;
        }
        KnownColumns.Detection detection = KnownColumns.detect(table.header());
        if (detection.mapping() != null) {
            return new Found(detection.mapping(), MappingSource.KNOWN_NAMES, "Recognised from the column names.");
        }
        return new Found(null, MappingSource.NONE, detection.problem());
    }

    /** Everything, the AI last. Used for the preview, where a person checks the result. */
    public Found suggest(Long companyId, CsvTable table) {
        Found found = withoutAi(companyId, table);
        if (found.mapping() != null || !connectionsService.aiAllowed(companyId)) {
            return found;
        }
        ColumnSuggester.Suggestion suggestion = suggester.suggest(table);
        if (suggestion.mapping() == null) {
            return new Found(null, MappingSource.NONE, suggestion.note());
        }
        return new Found(suggestion.mapping(), MappingSource.AI, suggestion.note());
    }

    /**
     * Remembers a mapping a person confirmed by loading a file with it, so the
     * next file with this header is read the same way. Recognised column names
     * need no saving. Joins the caller's transaction, so it is kept only if the
     * file is loaded.
     */
    @Transactional
    public void remember(Long companyId, CsvTable table, ColumnMapping mapping, MappingSource suggestedBy,
                         String actor) {
        KnownColumns.Detection known = KnownColumns.detect(table.header());
        if (mapping.equals(known.mapping())) {
            return;
        }
        String signature = KnownColumns.signature(table.header());
        Optional<SavedColumnMapping> existing = repository.findByCompanyIdAndHeaderSignature(companyId, signature);
        if (existing.isPresent() && existing.get().toMapping().equals(mapping)) {
            return;
        }

        if (existing.isPresent()) {
            existing.get().confirm(mapping, suggestedBy, actor, calendar.now());
        } else {
            repository.save(SavedColumnMapping.builder()
                    .companyId(companyId)
                    .headerSignature(signature)
                    .headerText(abbreviate(String.join(",", table.header()), 4000))
                    .symbolColumn(mapping.symbolColumn())
                    .quantityColumn(mapping.quantityColumn())
                    .tradeDateColumn(mapping.tradeDateColumn())
                    .suggestedBy(suggestedBy)
                    .confirmedBy(actor)
                    .confirmedAt(calendar.now())
                    .build());
        }
        auditService.record(companyId, AuditService.ENTITY_COLUMN_MAPPING, signature, "MAPPING_SAVED", actor,
                abbreviate(mapping.describe() + " (suggested by " + suggestedBy + ") for header "
                        + String.join(",", table.header()), 4000));
    }

    private Found saved(Long companyId, CsvTable table) {
        Optional<SavedColumnMapping> saved = repository.findByCompanyIdAndHeaderSignature(
                companyId, KnownColumns.signature(table.header()));
        if (saved.isEmpty()) {
            return null;
        }
        ColumnMapping mapping = saved.get().toMapping();
        if (!mapping.problems(table).isEmpty()) {
            return null;
        }
        return new Found(mapping, MappingSource.SAVED, "The columns " + saved.get().getConfirmedBy()
                + " confirmed for a file with this header on " + saved.get().getConfirmedAt().toLocalDate() + ".");
    }

    private static String abbreviate(String value, int max) {
        if (value.length() <= max) {
            return value;
        }
        return value.substring(0, max);
    }

}
