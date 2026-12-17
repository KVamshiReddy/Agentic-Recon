package com.agenticrecon.settlement;

/** Where the column mapping for a settlement file came from. */
public enum MappingSource {

    /** Confirmed by someone for an earlier file with the same header. */
    SAVED,

    /** Recognised from the column names, such as symbol,settled_shares. */
    KNOWN_NAMES,

    /** Suggested by the AI. Always confirmed by a person before anything is loaded. */
    AI,

    /** Chosen by a person. */
    MANUAL,

    /** No mapping yet: a person has to choose the columns. */
    NONE

}
