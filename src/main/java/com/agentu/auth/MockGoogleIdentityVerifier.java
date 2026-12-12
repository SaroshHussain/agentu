package com.agentu.auth;

import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Mock Google verifier used for Z1 and the demo.
 *
 * <p>The "one-time Google code" is {@code mock-google:<email>}. A real deployment replaces this
 * bean with Google ID-token verification, keeping {@link GoogleIdentityVerifier} unchanged.</p>
 *
 * <p>Preconditions: the code is non-null, at most {@code maxCodeLength} characters, starts with the
 * configured prefix, and the remaining text is a syntactically valid email. The postcondition is an
 * identity with a lowercased email and a non-blank display name.</p>
 */
@Component
@Profile("!google-oauth")
class MockGoogleIdentityVerifier implements GoogleIdentityVerifier {

    private static final Logger log = LoggerFactory.getLogger(MockGoogleIdentityVerifier.class);
    private static final Pattern EMAIL = Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final int MAX_EMAIL_LENGTH = 254;
    private static final int MAX_DISPLAY_NAME_LENGTH = 80;

    private final String prefix;
    private final int maxCodeLength;

    MockGoogleIdentityVerifier(
            @Value("${agentu.auth.mock-token-prefix:mock-google:}") String prefix,
            @Value("${agentu.auth.max-token-length:320}") int maxCodeLength
    ) {
        this.prefix = prefix;
        this.maxCodeLength = maxCodeLength;
    }

    @Override
    public Identity verify(String code, String requestedDisplayName) {
        // Precondition: reject codes that are absent, oversized or not mock Google codes.
        if (code == null || code.isBlank() || code.length() > maxCodeLength || !code.startsWith(prefix)) {
            throw rejected();
        }

        String email = code.substring(prefix.length()).trim().toLowerCase(Locale.ROOT);
        if (email.length() > MAX_EMAIL_LENGTH || !EMAIL.matcher(email).matches()) {
            throw rejected();
        }

        Identity identity = new Identity(
                "mock-google-subject:" + email,
                email,
                displayName(requestedDisplayName, email));

        // Postcondition: the identity is normalized and displayable.
        assert identity.email().equals(identity.email().toLowerCase(Locale.ROOT));
        assert !identity.displayName().isBlank();
        assert identity.displayName().length() <= MAX_DISPLAY_NAME_LENGTH;
        return identity;
    }

    private InvalidGoogleTokenException rejected() {
        log.warn("Rejected a malformed mock Google sign-in code");
        return new InvalidGoogleTokenException("The Google sign-in code is invalid");
    }

    private static String displayName(String requested, String email) {
        if (requested != null && !requested.isBlank()) {
            String trimmed = requested.trim();
            return trimmed.substring(0, Math.min(trimmed.length(), MAX_DISPLAY_NAME_LENGTH));
        }
        String localPart = email.substring(0, email.indexOf('@')).replaceAll("[._-]+", " ").trim();
        if (localPart.isEmpty()) {
            return "AgentU Student";
        }
        return Arrays.stream(localPart.split("\\s+"))
                .map(MockGoogleIdentityVerifier::capitalize)
                .collect(Collectors.joining(" "));
    }

    private static String capitalize(String word) {
        return Character.toUpperCase(word.charAt(0)) + word.substring(1);
    }
}
