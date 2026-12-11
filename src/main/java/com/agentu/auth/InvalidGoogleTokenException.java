package com.agentu.auth;

import org.springframework.http.HttpStatus;

/** Raised when the mock Google sign-in code is missing, too long or not shaped like an identity. */
public class InvalidGoogleTokenException extends ApiException {

    public InvalidGoogleTokenException(String message) {
        super(HttpStatus.UNAUTHORIZED, "INVALID_GOOGLE_TOKEN", message);
    }
}
