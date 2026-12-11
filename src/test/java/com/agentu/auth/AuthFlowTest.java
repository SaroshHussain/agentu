package com.agentu.auth;

import java.time.Instant;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Contract tests for Z1 sign-in, the current user and sign-out.
 *
 * <p>A bad or missing token must be rejected, and signing in with the same Google identity must
 * return the same stable user id.</p>
 */
class AuthFlowTest extends ApiTestSupport {

    @Test
    void signIn_withValidMockCode_returnsBearerSession() {
        String email = uniqueEmail();

        ApiClient.Reply reply = signIn(email);

        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.text("$.accessToken")).isNotBlank();
        assertThat(reply.text("$.email")).isEqualTo(email);
        assertThat(reply.text("$.displayName")).isNotBlank();
        assertThat(Instant.parse(reply.text("$.expiresAt"))).isAfter(Instant.now());
    }

    @Test
    void signIn_withMissingCode_isRejectedAsValidationFailure() {
        ApiClient.Reply reply = api.post("/api/auth/google", "{}", null);

        assertThat(reply.status()).isEqualTo(400);
        assertThat(reply.text("$.code")).isEqualTo("VALIDATION_FAILED");
    }

    @Test
    void signIn_withMalformedCode_isRejected() {
        ApiClient.Reply reply = api.post("/api/auth/google", "{\"serverAuthCode\":\"not-a-google-code\"}", null);

        assertThat(reply.status()).isEqualTo(401);
        assertThat(reply.text("$.code")).isEqualTo("INVALID_GOOGLE_TOKEN");
        assertThat(reply.hasHeader("X-Request-Id")).isTrue();
    }

    @Test
    void signIn_withExpiredOrUnknownTokenShape_isRejected() {
        ApiClient.Reply reply = api.post("/api/auth/google",
                "{\"serverAuthCode\":\"mock-google:not-an-email\"}", null);

        assertThat(reply.status()).isEqualTo(401);
        assertThat(reply.text("$.code")).isEqualTo("INVALID_GOOGLE_TOKEN");
    }

    @Test
    void signIn_throughAndroidExchangeAlias_works() {
        String email = uniqueEmail();

        ApiClient.Reply reply = api.post("/api/auth/exchange", signInBody(email), null);

        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.text("$.email")).isEqualTo(email);
    }

    @Test
    void me_withoutBearer_isRejected() {
        ApiClient.Reply reply = api.get("/api/me", null);

        assertThat(reply.status()).isEqualTo(401);
        assertThat(reply.text("$.code")).isEqualTo("INVALID_SESSION");
        assertThat(reply.text("$.requestId")).isNotBlank();
    }

    @Test
    void me_withBearer_returnsTheSignedInUser() {
        String email = uniqueEmail();
        String token = tokenFor(email);

        ApiClient.Reply reply = api.get("/api/me", token);

        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.text("$.email")).isEqualTo(email);
        assertThat(reply.text("$.id")).isNotBlank();
        assertThat(reply.list("$.connections")).hasSize(3);
    }

    @Test
    void logout_revokesTheBearerToken() {
        String token = tokenFor(uniqueEmail());

        ApiClient.Reply logout = api.post("/api/auth/logout", "", token);

        assertThat(logout.status()).isEqualTo(204);
        assertThat(api.get("/api/me", token).status()).isEqualTo(401);
    }

    @Test
    void signOutAlias_revokesTheBearerToken() {
        String token = tokenFor(uniqueEmail());

        assertThat(api.post("/api/signout", "", token).status()).isEqualTo(204);
        assertThat(api.get("/api/me", token).status()).isEqualTo(401);
    }

    @Test
    void signInTwice_withTheSameEmail_returnsTheSameUserAndNewTokens() {
        String email = uniqueEmail();

        ApiClient.Reply first = signIn(email);
        ApiClient.Reply second = signIn(email);

        assertThat(first.text("$.userId")).isEqualTo(second.text("$.userId"));
        assertThat(first.text("$.accessToken")).isNotEqualTo(second.text("$.accessToken"));
        assertThat(second.status()).isEqualTo(200);
    }

    @Test
    void sessionEndpoint_returnsTheSameShapeAsExchange() {
        String email = uniqueEmail();
        String token = tokenFor(email);

        ApiClient.Reply reply = api.get("/api/auth/session", token);

        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.text("$.accessToken")).isEqualTo(token);
        assertThat(reply.text("$.userId")).isNotBlank();
        assertThat(reply.text("$.email")).isEqualTo(email);
        assertThat(Instant.parse(reply.text("$.expiresAt"))).isAfter(Instant.now());
    }

    @Test
    void sessionEndpoint_withoutBearer_isRejected() {
        ApiClient.Reply reply = api.get("/api/auth/session", null);

        assertThat(reply.status()).isEqualTo(401);
        assertThat(reply.text("$.code")).isEqualTo("INVALID_SESSION");
    }

    @Test
    void healthEndpoint_staysPublic() {
        ApiClient.Reply reply = api.get("/api/health", null);

        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.text("$.status")).isEqualTo("UP");
    }
}
