package com.agenticrecon.common.error;

import org.springframework.http.HttpStatus;

import java.util.List;

/** Input that is well-formed but not acceptable, optionally with one message per problem. */
public class BadRequestException extends ApiException {

    private final List<String> errors;

    public BadRequestException(String message) {
        this(message, List.of());
    }

    public BadRequestException(String message, List<String> errors) {
        super(message);
        this.errors = List.copyOf(errors);
    }

    public List<String> errors() {
        return errors;
    }

    @Override
    public HttpStatus status() {
        return HttpStatus.BAD_REQUEST;
    }

}
