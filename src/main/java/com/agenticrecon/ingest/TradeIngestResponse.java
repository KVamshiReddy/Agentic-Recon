package com.agenticrecon.ingest;

import com.agenticrecon.ledger.LedgerService.RecordResult;

import java.time.LocalDate;

public record TradeIngestResponse(String fillId, LocalDate tradeDate, RecordResult result) {
}
