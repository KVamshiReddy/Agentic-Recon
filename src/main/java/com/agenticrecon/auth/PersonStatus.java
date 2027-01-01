package com.agenticrecon.auth;

/** Where someone stands: can they sign in, or are we waiting for them to choose a password? */
public enum PersonStatus {
    ACTIVE,
    /** Has a link to choose a password, and hasn't used it yet. */
    INVITED,
    INVITE_EXPIRED,
    DISABLED
}
