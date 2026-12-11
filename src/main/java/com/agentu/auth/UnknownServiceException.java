package com.agentu.auth;

import org.springframework.http.HttpStatus;

/** Raised when a connection path names a service outside Classroom, Gmail and Drive. */
public class UnknownServiceException extends ApiException {

    public UnknownServiceException(String message) {
        super(HttpStatus.BAD_REQUEST, "UNKNOWN_SERVICE", message);
    }
}
