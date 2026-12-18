package com.agenticrecon.ingest;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Why a fill is cancelled. Required: it goes into the audit trail. */
public record TradeCancelRequest(@NotBlank @Size(max = 1000) String reason) {
}
