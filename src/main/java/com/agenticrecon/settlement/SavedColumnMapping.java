package com.agenticrecon.settlement;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * A column mapping someone confirmed for a settlement file layout, so the next
 * file with the same header is read the same way. One per company and header
 * layout ({@link KnownColumns#signature}).
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "settlement_column_mappings")
public class SavedColumnMapping {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** The company this row belongs to. Every query filters by it. */
    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "header_signature", nullable = false)
    private String headerSignature;

    /** The header as it appeared, for people reading the table. */
    @Column(name = "header_text", nullable = false)
    private String headerText;

    @Column(name = "symbol_column", nullable = false)
    private String symbolColumn;

    @Column(name = "quantity_column", nullable = false)
    private String quantityColumn;

    @Column(name = "trade_date_column")
    private String tradeDateColumn;

    @Enumerated(EnumType.STRING)
    @Column(name = "suggested_by", nullable = false)
    private MappingSource suggestedBy;

    @Column(name = "confirmed_by", nullable = false)
    private String confirmedBy;

    @Column(name = "confirmed_at", nullable = false)
    private LocalDateTime confirmedAt;

    public ColumnMapping toMapping() {
        return new ColumnMapping(symbolColumn, quantityColumn, tradeDateColumn);
    }

    /** Replaces the mapping with a newly confirmed one. */
    void confirm(ColumnMapping mapping, MappingSource source, String actor, LocalDateTime at) {
        this.symbolColumn = mapping.symbolColumn();
        this.quantityColumn = mapping.quantityColumn();
        this.tradeDateColumn = mapping.tradeDateColumn();
        this.suggestedBy = source;
        this.confirmedBy = actor;
        this.confirmedAt = at;
    }

}
