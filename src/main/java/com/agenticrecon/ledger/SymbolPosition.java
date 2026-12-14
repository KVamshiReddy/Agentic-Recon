package com.agenticrecon.ledger;

import java.math.BigDecimal;

/** One symbol's total ledger position for a trade date. */
public record SymbolPosition(String symbol, BigDecimal shares) {
}
