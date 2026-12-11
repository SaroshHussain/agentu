package com.agentu.auth;

/**
 * Error envelope returned by every AgentU API failure.
 *
 * @param code stable machine-readable code
 * @param message human-readable message with no internal details
 * @param requestId correlation id that also appears in the {@code X-Request-Id} response header
 */
public record ApiError(String code, String message, String requestId) {
}
