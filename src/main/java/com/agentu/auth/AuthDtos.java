package com.agentu.auth;

import java.time.Instant;
import java.util.List;

/**
 * Wire models for the authentication contract.
 *
 * <p>The names match [`docs/BACKEND_API_CONTRACT.md`](../../../../../docs/BACKEND_API_CONTRACT.md)
 * in the Android repository where the field is shared with the mobile client.</p>
 */
public final class AuthDtos {

    private AuthDtos() {
    }

    /** Sign-in request. The mock verifier accepts {@code serverAuthCode} or {@code idToken}. */
    public record GoogleSignInRequest(String serverAuthCode, String idToken, String displayName) {
    }

    /** Issued session. {@code accessToken} is the AgentU bearer, never a Google token. */
    public record SessionResponse(
            String accessToken,
            Instant expiresAt,
            String userId,
            String email,
            String displayName,
            String photoUrl,
            List<String> grantedScopes
    ) {
    }

    /** Current user plus the three connection flags, so one request can refresh the profile screen. */
    public record MeResponse(String id, String email, String displayName, List<ConnectionView> connections) {
    }

    /**
     * State of one external service.
     *
     * @param service lowercase wire name: {@code classroom}, {@code gmail} or {@code drive}
     * @param connected true when the account row exists
     * @param accountEmail account the service is connected with, or null when disconnected
     */
    public record ConnectionView(String service, boolean connected, String accountEmail) {
    }
}
