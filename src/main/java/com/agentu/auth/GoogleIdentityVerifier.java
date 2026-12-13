package com.agentu.auth;

import com.agentu.google.GoogleWorkspaceAccess.Tokens;

/**
 * Verifies a Google sign-in code and returns the stable identity behind it.
 *
 * <p>The configured verifier supports the Google credential submitted by the sign-in client.</p>
 */
interface GoogleIdentityVerifier {

    Identity verify(String code, String requestedDisplayName);

    default Identity verifyIdToken(String token, String requestedDisplayName) {
        return verify(token, requestedDisplayName);
    }

    /**
     * Verified person.
     *
     * @param subject stable identity key, never displayed
     * @param email lowercased account email
     * @param displayName non-blank name of at most 80 characters
     */
    record Identity(String subject, String email, String displayName, String photoUrl, Tokens tokens) {
        Identity(String subject, String email, String displayName) {
            this(subject, email, displayName, null, null);
        }

        Identity withTokens(Tokens grant) {
            return new Identity(subject, email, displayName, photoUrl, grant);
        }
    }
}
