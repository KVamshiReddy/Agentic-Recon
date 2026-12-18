package com.agenticrecon.ingest;

import com.agenticrecon.ledger.LedgerService.CancelResult;

import java.time.LocalDate;

/**
 * The outcome of cancelling a fill.
 *
 * @param rerunNeeded true when the trade date was already reconciled: its
 *                    breaks still reflect the cancelled fill until it is run again
 */
public record TradeCancelResponse(String fillId, LocalDate tradeDate, CancelResult result, boolean rerunNeeded) {
}
