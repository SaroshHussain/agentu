package com.agentu.auth;

/**
 * Verifies a Google sign-in code and returns the stable identity behind it.
 *
 * <p>Z1 ships the mock implementation. Replacing it with real Google ID-token verification is a
 * one-class change because the rest of the backend only sees this interface.</p>
 */
interface GoogleIdentityVerifier {

    Identity verify(String code, String requestedDisplayName);

    /**
     * Verified person.
     *
     * @param subject stable identity key, never displayed
     * @param email lowercased account email
     * @param displayName non-blank name of at most 80 characters
     */
    record Identity(String subject, String email, String displayName) {
    }
}
