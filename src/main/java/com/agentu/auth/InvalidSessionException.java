package com.agentu.auth;

import org.springframework.http.HttpStatus;

/** Raised when a request has no bearer token, or the token is unknown, malformed or expired. */
public class InvalidSessionException extends ApiException {

    public InvalidSessionException(String message) {
        super(HttpStatus.UNAUTHORIZED, "INVALID_SESSION", message);
    }
}
