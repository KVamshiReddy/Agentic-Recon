package com.agenticrecon.common.error;

import org.springframework.http.HttpStatus;

/** Something the request needs is switched off or could not be reached. Nothing was changed. */
public class ServiceUnavailableException extends ApiException {

    public ServiceUnavailableException(String message) {
        super(message);
    }

    @Override
    public HttpStatus status() {
        return HttpStatus.SERVICE_UNAVAILABLE;
    }

}
