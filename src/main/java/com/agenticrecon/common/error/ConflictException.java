package com.agenticrecon.common.error;

import org.springframework.http.HttpStatus;

/** The request is valid but clashes with the current state, e.g. an illegal status change. */
public class ConflictException extends ApiException {

    public ConflictException(String message) {
        super(message);
    }

    @Override
    public HttpStatus status() {
        return HttpStatus.CONFLICT;
    }

}
