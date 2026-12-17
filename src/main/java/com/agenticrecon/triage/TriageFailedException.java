package com.agenticrecon.triage;

import com.agenticrecon.common.error.ServiceUnavailableException;

/** The triage gave no usable answer. Nothing is recorded on the break. */
public class TriageFailedException extends ServiceUnavailableException {

    public TriageFailedException(String message) {
        super(message);
    }

}
