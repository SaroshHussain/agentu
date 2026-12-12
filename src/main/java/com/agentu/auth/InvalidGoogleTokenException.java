package com.agentu.auth;

import org.springframework.http.HttpStatus;

/** Raised when the configured Google verifier rejects a sign-in credential. */
public class InvalidGoogleTokenException extends ApiException {

    public InvalidGoogleTokenException(String message) {
        super(HttpStatus.UNAUTHORIZED, "INVALID_GOOGLE_TOKEN", message);
    }
}
