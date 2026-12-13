package com.agentu.auth;

import java.util.List;
import java.util.UUID;

import com.agentu.common.persistence.UserAccount;
import com.agentu.google.GoogleWorkspaceAccess;
import org.springframework.beans.factory.ObjectProvider;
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

    private final ObjectProvider<GoogleWorkspaceAccess> workspace;

    SessionService(GoogleIdentityVerifier verifier, AccountService accounts, SessionStore sessions,
                   ObjectProvider<GoogleWorkspaceAccess> workspace) {
        this.verifier = verifier;
        this.accounts = accounts;
        this.sessions = sessions;
        this.workspace = workspace;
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
        GoogleWorkspaceAccess google = workspace.getIfAvailable();
        if (google != null) {
            google.accept(user.getId(), identity.tokens());
        }
        SessionStore.Issued issued = sessions.issue(user.getId(), identity.photoUrl());

        log.info("Signed in user {}", user.getId());
        return new AuthDtos.SessionResponse(
                issued.token(),
                issued.expiresAt(),
                user.getId().toString(),
                user.getEmail(),
                user.getDisplayName(), identity.photoUrl(), grantedScopes(user.getId()));
    }

    List<String> grantedScopes(UUID userId) {
        GoogleWorkspaceAccess google = workspace.getIfAvailable();
        return google == null ? List.of() : google.scopes(userId);
    }
}
