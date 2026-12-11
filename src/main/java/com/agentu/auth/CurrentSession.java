package com.agentu.auth;

import java.time.Instant;
import java.util.UUID;

/**
 * Authenticated request context placed on the servlet request by the interceptor.
 *
 * @param token the presented bearer token, kept so sign-out can revoke it
 * @param userId the signed-in AgentU user
 * @param expiresAt session expiry
 */
record CurrentSession(String token, UUID userId, Instant expiresAt) {
}
