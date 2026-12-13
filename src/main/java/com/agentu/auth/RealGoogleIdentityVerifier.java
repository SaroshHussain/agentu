package com.agentu.auth;

import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.agentu.google.GoogleWorkspaceAccess;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;

@Component
@Profile("google-oauth")
class RealGoogleIdentityVerifier implements GoogleIdentityVerifier {

    private static final Logger log = LoggerFactory.getLogger(RealGoogleIdentityVerifier.class);
    private static final Set<String> GOOGLE_ISSUERS = Set.of("accounts.google.com", "https://accounts.google.com");

    private final ClientRegistration google;
    private final String mobileRedirect;
    private final RestClient http;
    private final NimbusJwtDecoder verifier;

    RealGoogleIdentityVerifier(ClientRegistrationRepository registrations,
            @Value("${agentu.auth.google.mobile-redirect-uri:}") String mobileRedirect) {
        this.google = registrations.findByRegistrationId("google");
        this.mobileRedirect = mobileRedirect;
        var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        var requests = new JdkClientHttpRequestFactory(client);
        requests.setReadTimeout(Duration.ofSeconds(10));
        this.http = RestClient.builder().requestFactory(requests).build();
        this.verifier = NimbusJwtDecoder.withJwkSetUri(google.getProviderDetails().getJwkSetUri())
                .restOperations(new RestTemplate(requests))
                .build();
        this.verifier.setJwtValidator(JwtValidators.createDefaultWithValidators(
                new JwtClaimValidator<String>("iss", issuer -> issuer != null && GOOGLE_ISSUERS.contains(issuer)),
                new JwtClaimValidator<List<String>>("aud",
                        audience -> audience != null && audience.contains(google.getClientId())),
                new JwtClaimValidator<>("exp", expiration -> expiration != null)));
    }

    @Override
    public Identity verify(String code, String requestedDisplayName) {
        if (code == null || code.isBlank() || code.length() > 4096 || code.startsWith("mock-google:")) {
            throw rejected();
        }
        var fields = new LinkedMultiValueMap<String, String>();
        fields.add("grant_type", "authorization_code");
        fields.add("code", code);
        fields.add("client_id", google.getClientId());
        fields.add("client_secret", google.getClientSecret());
        fields.add("redirect_uri", mobileRedirect);

        TokenResponse tokens;
        try {
            tokens = http.post().uri(google.getProviderDetails().getTokenUri())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(fields).retrieve().body(TokenResponse.class);
        } catch (RestClientResponseException exception) {
            log.warn("Google OAuth code exchange returned HTTP {}", exception.getStatusCode().value());
            if (exception.getStatusCode().is4xxClientError()) {
                throw rejected();
            }
            throw new GoogleUnavailableException();
        } catch (RestClientException exception) {
            log.warn("Google OAuth code exchange could not complete ({})", exception.getClass().getSimpleName());
            throw new GoogleUnavailableException();
        }
        if (tokens == null || tokens.idToken() == null || tokens.idToken().isBlank()) {
            log.warn("Google OAuth code exchange returned no ID token");
            throw rejected();
        }
        Identity identity = verifyIdToken(tokens.idToken(), requestedDisplayName);
        if (tokens.accessToken() == null || tokens.accessToken().isBlank()) {
            return identity;
        }
        Instant expiresAt = tokens.expiresIn() == null ? Instant.EPOCH : Instant.now().plusSeconds(tokens.expiresIn());
        return identity.withTokens(new GoogleWorkspaceAccess.Tokens(tokens.accessToken(), tokens.refreshToken(),
                expiresAt, GoogleWorkspaceAccess.parseScopes(tokens.scope())));
    }

    @Override
    public Identity verifyIdToken(String token, String requestedDisplayName) {
        if (token == null || token.isBlank() || token.length() > 8192 || token.chars().filter(c -> c == '.').count() != 2) {
            throw rejected();
        }
        Jwt jwt;
        try {
            jwt = verifier.decode(token);
        } catch (JwtException | IllegalArgumentException exception) {
            log.warn("Google OAuth ID token validation failed ({})", exception.getClass().getSimpleName());
            throw rejected();
        }
        return fromClaims(jwt.getClaims());
    }

    static Identity fromClaims(Map<String, Object> claims) {
        String subject = text(claims, "sub");
        String email = text(claims, "email").toLowerCase(Locale.ROOT);
        int at = email.indexOf('@');
        if (subject.isBlank() || subject.length() > 255 || email.length() > 254
                || at < 1 || at == email.length() - 1 || !Boolean.TRUE.equals(claims.get("email_verified"))) {
            throw rejected();
        }
        String name = text(claims, "name");
        if (name.isBlank()) {
            name = email.substring(0, at);
        }
        int length = Math.min(name.codePointCount(0, name.length()), 80);
        String picture = text(claims, "picture");
        return new Identity("google:" + subject, email, name.substring(0, name.offsetByCodePoints(0, length)),
                picture.isBlank() ? null : picture, null);
    }

    private static String text(Map<String, Object> claims, String key) {
        return claims.get(key) instanceof String value ? value.strip() : "";
    }

    private static InvalidGoogleTokenException rejected() {
        return new InvalidGoogleTokenException("Google sign-in could not be verified.");
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record TokenResponse(@JsonProperty("id_token") String idToken,
            @JsonProperty("access_token") String accessToken, @JsonProperty("refresh_token") String refreshToken,
            @JsonProperty("expires_in") Long expiresIn, String scope) {
    }

    private static class GoogleUnavailableException extends ApiException {

        GoogleUnavailableException() {
            super(HttpStatus.BAD_GATEWAY, "GOOGLE_UNAVAILABLE", "Google sign-in is temporarily unavailable.");
        }
    }
}
