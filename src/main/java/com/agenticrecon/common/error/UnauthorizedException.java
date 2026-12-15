package com.agenticrecon.common.error;

import org.springframework.http.HttpStatus;

/** The caller is not signed in, or their sign-in failed. */
public class UnauthorizedException extends ApiException {

    public UnauthorizedException(String message) {
        super(message);
    }

    @Override
    public HttpStatus status() {
        return HttpStatus.UNAUTHORIZED;
    }

}
