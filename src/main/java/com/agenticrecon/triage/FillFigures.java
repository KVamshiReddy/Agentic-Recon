package com.agenticrecon.triage;

import com.agenticrecon.ledger.TradeRecord;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Figures about a symbol's fills that explain most breaks, worked out here so
 * the AI never has to do arithmetic:
 *
 * - the ledger total, and the total rounded once to the settlement precision
 *   (what the clearing house settles if it rounds the position);
 * - the total if each fill is rounded on its own first (some clearing houses
 *   do this, and the difference adds up over many fills);
 * - fills that look like duplicates: the same side, shares and price.
 *
 * Sells count as minus, buys as plus. Cancelled fills are left out: they no
 * longer count towards the position.
 */
public record FillFigures(
        BigDecimal ledgerTotal,
        BigDecimal totalRoundedOnce,
        BigDecimal totalIfEachFillRounded,
        List<String> possibleDuplicateFillIds
) {

    public static FillFigures of(List<TradeRecord> fills, int settlementScale, RoundingMode rounding) {
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal eachRounded = BigDecimal.ZERO;
        Map<String, List<String>> fillIdsByShape = new HashMap<>();

        for (TradeRecord fill : fills) {
            if (fill.isCancelled()) {
                continue;
            }
            total = total.add(fill.signedShares());
            eachRounded = eachRounded.add(fill.signedShares().setScale(settlementScale, rounding));

            String shape = fill.getSide() + " " + fill.getShares().stripTrailingZeros().toPlainString() + "@"
                    + fill.getPrice().stripTrailingZeros().toPlainString();
            List<String> ids = fillIdsByShape.get(shape);
            if (ids == null) {
                ids = new ArrayList<>();
                fillIdsByShape.put(shape, ids);
            }
            ids.add(fill.getFillId());
        }

        List<String> duplicates = new ArrayList<>();
        for (List<String> ids : fillIdsByShape.values()) {
            if (ids.size() > 1) {
                duplicates.addAll(ids);
            }
        }
        duplicates.sort(null);

        return new FillFigures(total, total.setScale(settlementScale, rounding), eachRounded, duplicates);
    }

}
