package com.agentu.auth;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.Date;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GoogleOAuthVerifierTest {

    private static final String CLIENT_ID = "test-web.apps.googleusercontent.com";
    private static final String ISSUER = "https://accounts.google.com";

    @Test
    void exchangesAnAndroidCodeAndVerifiesSignedIdentity() throws Exception {
        RSAKey key = new RSAKeyGenerator(2048).keyID("signing-key").generate();
        Instant now = Instant.now();
        String valid = signedToken(key, ISSUER, CLIENT_ID, now.plusSeconds(600), true);
        var form = new AtomicReference<Map<String, String>>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/keys", exchange -> reply(exchange, new JWKSet(key.toPublicJWK()).toString()));
        server.createContext("/token", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            form.set(Arrays.stream(body.split("&")).map(part -> part.split("=", 2))
                    .collect(Collectors.toMap(pair -> decode(pair[0]), pair -> decode(pair[1]))));
            reply(exchange, "{\"id_token\":\"" + valid + "\",\"token_type\":\"Bearer\"}");
        });
        server.start();

        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            var registration = ClientRegistration.withRegistrationId("google")
                    .clientId(CLIENT_ID).clientSecret("test-only")
                    .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                    .authorizationUri(base + "/authorize").tokenUri(base + "/token")
                    .jwkSetUri(base + "/keys")
                    .redirectUri(base + "/login/oauth2/code/google")
                    .build();
            var verifier = new RealGoogleIdentityVerifier(new InMemoryClientRegistrationRepository(registration), "");

            assertThat(verifier.verify("one-time-code", "Unverified Name"))
                    .isEqualTo(new GoogleIdentityVerifier.Identity("google:12345", "student@example.test", "Student"));
            assertThat(form.get()).containsEntry("code", "one-time-code")
                    .containsEntry("redirect_uri", "")
                    .containsEntry("grant_type", "authorization_code")
                    .containsEntry("client_id", CLIENT_ID);
            assertThat(verifier.verifyIdToken(valid, null).subject()).isEqualTo("google:12345");
            assertThatThrownBy(() -> verifier.verify("mock-google:student@example.test", null))
                    .isInstanceOf(InvalidGoogleTokenException.class);
            assertThatThrownBy(() -> verifier.verifyIdToken(
                    signedToken(key, ISSUER, "wrong-client", now.plusSeconds(600), true), null))
                    .isInstanceOf(InvalidGoogleTokenException.class);
            assertThatThrownBy(() -> verifier.verifyIdToken(
                    signedToken(key, "https://other.example", CLIENT_ID, now.plusSeconds(600), true), null))
                    .isInstanceOf(InvalidGoogleTokenException.class);
            assertThatThrownBy(() -> verifier.verifyIdToken(
                    signedToken(key, ISSUER, CLIENT_ID, now.minusSeconds(600), true), null))
                    .isInstanceOf(InvalidGoogleTokenException.class);
            assertThatThrownBy(() -> verifier.verifyIdToken(
                    signedToken(key, ISSUER, CLIENT_ID, now.plusSeconds(600), false), null))
                    .isInstanceOf(InvalidGoogleTokenException.class);
        } finally {
            server.stop(0);
        }
    }

    private static String signedToken(RSAKey key, String issuer, String audience, Instant expiry, boolean verified)
            throws Exception {
        var claims = new JWTClaimsSet.Builder().issuer(issuer).audience(audience).subject("12345")
                .issueTime(Date.from(expiry.minusSeconds(1200))).expirationTime(Date.from(expiry))
                .claim("email", "Student@example.test").claim("email_verified", verified).claim("name", "Student")
                .build();
        var token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(), claims);
        token.sign(new RSASSASigner(key));
        return token.serialize();
    }

    private static String decode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    private static void reply(HttpExchange exchange, String body) throws IOException {
        byte[] payload = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, payload.length);
        try (var response = exchange.getResponseBody()) {
            response.write(payload);
        }
    }
}
