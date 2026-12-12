package com.agentu.auth;

import com.agentu.common.persistence.UserAccount;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Orchestrates Z1 sign-in: verify the Google code, resolve the account, issue an AgentU bearer.
 */
@Service
class SessionService {

    private static final Logger log = LoggerFactory.getLogger(SessionService.class);

    private final GoogleIdentityVerifier verifier;
    private final AccountService accounts;
    private final SessionStore sessions;

    SessionService(GoogleIdentityVerifier verifier, AccountService accounts, SessionStore sessions) {
        this.verifier = verifier;
        this.accounts = accounts;
        this.sessions = sessions;
    }

    /**
     * Signs a student in.
     *
     * @param request the mobile sign-in body; may be null when the client sent no JSON
     * @return a new AgentU session
     * @throws ApiValidationException when neither code field is present
     * @throws InvalidGoogleTokenException when the code fails verification
     */
    AuthDtos.SessionResponse signIn(AuthDtos.GoogleSignInRequest request) {
        if (request == null) {
            throw new ApiValidationException("A sign-in request body is required");
        }
        if (request.serverAuthCode() != null && !request.serverAuthCode().isBlank()) {
            return issue(verifier.verify(request.serverAuthCode(), request.displayName()));
        }
        if (request.idToken() != null && !request.idToken().isBlank()) {
            return issue(verifier.verifyIdToken(request.idToken(), request.displayName()));
        }
        throw new ApiValidationException("serverAuthCode or idToken is required");
    }

    AuthDtos.SessionResponse issue(GoogleIdentityVerifier.Identity identity) {
        UserAccount user = accounts.resolve(identity);
        SessionStore.Issued issued = sessions.issue(user.getId());

        log.info("Signed in user {}", user.getId());
        return new AuthDtos.SessionResponse(
                issued.token(),
                issued.expiresAt(),
                user.getId().toString(),
                user.getEmail(),
                user.getDisplayName());
    }

}
