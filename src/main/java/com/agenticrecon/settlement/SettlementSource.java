package com.agenticrecon.settlement;

/** Where a settlement record came from. */
public enum SettlementSource {

    /** Derived from the ledger by {@link SettlementService#generate}, optionally with injected faults. */
    SIMULATED,

    /** Loaded from an uploaded settlement file. */
    FILE

}
