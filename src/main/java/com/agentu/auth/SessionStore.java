package com.agentu.auth;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * In-memory store of short-lived AgentU bearer sessions.
 *
 * <p>Thread safety: the map is a {@link ConcurrentHashMap}, tokens come from {@link SecureRandom},
 * and expiry is checked against the injected {@link Clock}. A restart revokes every session, which
 * is deliberate: the client signs in again instead of keeping a token on disk.</p>
 *
 * <p>Invariant: a stored session always has a non-null user, a positive lifetime, and an expiry
 * after its issue time.</p>
 */
@Component
class SessionStore {

    private static final int TOKEN_BYTES = 32;
    private static final String TOKEN_PREFIX = "agtu_";

    private final ConcurrentMap<String, Session> sessions = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final Duration ttl;
    private final Clock clock;

    SessionStore(@Value("${agentu.auth.session-ttl:PT8H}") Duration ttl, Clock clock) {
        // Precondition: a session must live for a positive amount of time.
        if (ttl == null || ttl.isZero() || ttl.isNegative()) {
            throw new IllegalArgumentException("The session TTL must be positive");
        }
        this.ttl = ttl;
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Issues a new opaque bearer token for the user.
     *
     * @param userId signed-in AgentU user
     * @return the token and its expiry
     */
    Issued issue(UUID userId) {
        return issue(userId, null);
    }

    Issued issue(UUID userId, String photoUrl) {
        Objects.requireNonNull(userId, "userId");

        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        String token = TOKEN_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant issuedAt = clock.instant();
        Instant expiresAt = issuedAt.plus(ttl);
        sessions.put(token, new Session(userId, issuedAt, expiresAt, photoUrl));

        // Postcondition and invariant: the token is stored and the lifetime is positive.
        assert sessions.containsKey(token);
        assert expiresAt.isAfter(issuedAt);
        return new Issued(token, expiresAt);
    }

    /**
     * Finds a live session and lazily removes it when it has expired.
     *
     * @param token bearer token from the request, may be null
     * @return the session when it exists and is still valid
     */
    Optional<Session> find(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        Session session = sessions.get(token);
        if (session == null) {
            return Optional.empty();
        }
        if (!session.expiresAt().isAfter(clock.instant())) {
            sessions.remove(token, session);
            return Optional.empty();
        }
        return Optional.of(session);
    }

    /**
     * Revokes a token. Signing out twice is safe.
     *
     * @param token bearer token, may be null
     * @return true when a live session was removed
     */
    boolean revoke(String token) {
        return token != null && sessions.remove(token) != null;
    }

    /** Number of retained sessions, including expired ones that have not been looked up again. */
    int activeSessions() {
        return sessions.size();
    }

    /** Stored session. */
    record Session(UUID userId, Instant issuedAt, Instant expiresAt, String photoUrl) {
    }

    /** Result of issuing a token. */
    record Issued(String token, Instant expiresAt) {
    }
}
