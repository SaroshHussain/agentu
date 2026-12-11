package com.agentu.auth;

import org.springframework.http.HttpStatus;

/**
 * Base class for errors that are safe to return to the mobile client.
 *
 * <p>The {@code code} is a stable machine value, while the message is human-readable. Request
 * details are never included because the client does not display raw error bodies.</p>
 */
public abstract class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    protected ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }
}
