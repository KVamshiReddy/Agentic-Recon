package com.agenticrecon.ingest;

import java.time.LocalDate;

public record SimulationResult(LocalDate tradeDate, int requested, int recorded, int duplicates) {
}
