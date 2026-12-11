package com.agentu.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Rejects every protected {@code /api/**} request unless it carries a live AgentU bearer token.
 *
 * <p>On success the request attribute {@link #ATTRIBUTE} holds a {@link CurrentSession}. Missing,
 * oversized, unknown and expired tokens all produce the same 401 envelope so the client cannot
 * probe which tokens existed.</p>
 */
@Component
class SessionAuthInterceptor implements HandlerInterceptor {

    static final String ATTRIBUTE = "agentu.currentSession";
    private static final String BEARER_PREFIX = "Bearer ";

    private final SessionStore sessions;
    private final int maxTokenLength;

    SessionAuthInterceptor(
            SessionStore sessions,
            @Value("${agentu.auth.max-token-length:320}") int maxTokenLength
    ) {
        this.sessions = sessions;
        this.maxTokenLength = maxTokenLength;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod)) {
            return true;
        }

        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || header.length() < BEARER_PREFIX.length()
                || !header.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            throw new InvalidSessionException("A bearer token is required");
        }

        String token = header.substring(BEARER_PREFIX.length()).trim();
        if (token.isEmpty() || token.length() > maxTokenLength) {
            throw new InvalidSessionException("The bearer token is invalid");
        }

        SessionStore.Session session = sessions.find(token)
                .orElseThrow(() -> new InvalidSessionException("The session is invalid or has expired"));
        request.setAttribute(ATTRIBUTE, new CurrentSession(token, session.userId(), session.expiresAt()));
        return true;
    }
}
