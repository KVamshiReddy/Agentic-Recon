package com.agenticrecon.common.error;

import org.springframework.http.HttpStatus;

/**
 * An error the caller can act on. {@link GlobalExceptionHandler} turns it into
 * an RFC 7807 problem response with this status and message.
 */
public abstract class ApiException extends RuntimeException {

    protected ApiException(String message) {
        super(message);
    }

    public abstract HttpStatus status();

}
