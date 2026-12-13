package com.agentu.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Z1 authentication endpoints.
 *
 * <p>Both {@code /api/auth/google} and the Android contract alias {@code /api/auth/exchange} accept
 * a credential for the active sign-in provider and return an AgentU bearer. {@code /api/signout} mirrors {@code
 * /api/auth/logout} for the mobile client.</p>
 */
@RestController
class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);

    private final SessionService sessions;
    private final SessionStore sessionStore;
    private final CurrentUser currentUser;
    private final ConnectionManager connections;

    AuthController(
            SessionService sessions,
            SessionStore sessionStore,
            CurrentUser currentUser,
            ConnectionManager connections
    ) {
        this.sessions = sessions;
        this.sessionStore = sessionStore;
        this.currentUser = currentUser;
        this.connections = connections;
    }

    /**
     * Exchanges a verified Google sign-in code for an AgentU session.
     *
     * @param request sign-in body
     * @return the bearer session
     */
    @PostMapping({"/api/auth/google", "/api/auth/exchange"})
    public AuthDtos.SessionResponse signIn(
            @RequestBody(required = false) AuthDtos.GoogleSignInRequest request
    ) {
        return sessions.signIn(request);
    }

    /**
     * Returns the signed-in student and the three connection flags.
     *
     * @return the current profile
     */
    @GetMapping("/api/me")
    public AuthDtos.MeResponse me() {
        CurrentUser.Profile profile = currentUser.current()
                .orElseThrow(() -> new InvalidSessionException("No user is signed in"));
        return new AuthDtos.MeResponse(
                profile.id().toString(),
                profile.email(),
                profile.displayName(),
                connections.list(profile.id()));
    }

    /**
     * Returns the session model for the presented bearer.
     *
     * <p>This mirrors the {@code AUTH_EXCHANGE} response so the Android {@code SESSION} route can
     * refresh the profile after a cold start. The bearer is required even though the contract marks
     * it optional, because there is no other way to identify the account.</p>
     *
     * @param session the validated request session
     * @return the session model with the same field names as the exchange response
     */
    @GetMapping("/api/auth/session")
    public AuthDtos.SessionResponse session(
            @RequestAttribute(SessionAuthInterceptor.ATTRIBUTE) CurrentSession session
    ) {
        CurrentUser.Profile profile = currentUser.current()
                .orElseThrow(() -> new InvalidSessionException("No user is signed in"));
        return new AuthDtos.SessionResponse(
                session.token(),
                session.expiresAt(),
                profile.id().toString(),
                profile.email(),
                profile.displayName(),
                sessionStore.find(session.token()).map(SessionStore.Session::photoUrl).orElse(null),
                sessions.grantedScopes(profile.id()));
    }

    /**
     * Revokes the presented bearer token. The response deliberately has no body.
     *
     * @param session the validated request session
     */
    @PostMapping({"/api/auth/logout", "/api/signout"})
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@RequestAttribute(SessionAuthInterceptor.ATTRIBUTE) CurrentSession session) {
        sessionStore.revoke(session.token());
        log.info("Signed out user {}", session.userId());
    }
}
