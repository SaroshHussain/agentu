package com.agentu.auth;

import org.springframework.http.HttpStatus;

/** Raised when a request body is present but does not contain the required fields. */
public class ApiValidationException extends ApiException {

    public ApiValidationException(String message) {
        super(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", message);
    }
}
