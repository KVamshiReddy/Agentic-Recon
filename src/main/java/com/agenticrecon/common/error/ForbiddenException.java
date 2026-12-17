package com.agenticrecon.common.error;

import org.springframework.http.HttpStatus;

/** Signed in, but this caller may not do this. */
public class ForbiddenException extends ApiException {

    public ForbiddenException(String message) {
        super(message);
    }

    @Override
    public HttpStatus status() {
        return HttpStatus.FORBIDDEN;
    }

}
