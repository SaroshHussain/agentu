package com.agentu.auth;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GoogleOAuthConfigurationTest {

    private static final String CALLBACK = "http://localhost:8080/login/oauth2/code/google";

    @TempDir
    Path temporary;

    private final GoogleOAuthConfiguration configuration = new GoogleOAuthConfiguration();

    @Test
    void environmentCredentialsOverrideLocalValuesWithoutReadingJson() {
        var environment = environment(Map.of(
                "GOOGLE_CLIENT_ID", "local-test.apps.googleusercontent.com",
                "GOOGLE_CLIENT_SECRET", "local-test-only",
                "GOOGLE_REDIRECT_URI", CALLBACK,
                "GOOGLE_AUTH_URI", "https://accounts.google.com/o/oauth2/auth",
                "GOOGLE_TOKEN_URI", "https://oauth2.googleapis.com/token"));
        environment.getPropertySources().addFirst(new MapPropertySource("injected", Map.of(
                "GOOGLE_CLIENT_ID", "injected-test.apps.googleusercontent.com",
                "GOOGLE_CLIENT_SECRET", "injected-test-only")));

        var google = configuration.googleClientRegistration(temporary.resolve("absent.json"), "",
                "https://www.googleapis.com/auth/classroom.coursework.me.readonly",
                environment, JsonMapper.builder().build()).findByRegistrationId("google");
        assertThat(google.getClientId()).isEqualTo("injected-test.apps.googleusercontent.com");
        assertThat(google.getClientSecret()).isEqualTo("injected-test-only");
        assertThat(google.getRedirectUri()).isEqualTo(CALLBACK);
        assertThat(google.getProviderDetails().getAuthorizationUri())
                .isEqualTo("https://accounts.google.com/o/oauth2/auth");
        assertThat(google.getProviderDetails().getTokenUri()).isEqualTo("https://oauth2.googleapis.com/token");
        assertThat(google.getScopes()).contains("openid", "profile", "email",
                "https://www.googleapis.com/auth/classroom.coursework.me.readonly");
    }

    @Test
    void fallsBackToLocalWebJsonWithoutEnvironmentCredentials() throws IOException {
        var google = configuration.googleClientRegistration(localJson(), CALLBACK, "",
                environment(Map.of()), JsonMapper.builder().build()).findByRegistrationId("google");
        assertThat(google.getClientId()).isEqualTo("fallback-test.apps.googleusercontent.com");
        assertThat(google.getRedirectUri()).isEqualTo(CALLBACK);
    }

    @Test
    void incompleteEnvironmentCredentialsDoNotMixWithJson() throws IOException {
        Path fallback = localJson();
        var environment = environment(Map.of("GOOGLE_CLIENT_ID", "env-test.apps.googleusercontent.com"));
        assertThatThrownBy(() -> configuration.googleClientRegistration(
                fallback, CALLBACK, "", environment, JsonMapper.builder().build()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("required");
    }

    @Test
    void refusesNonGoogleTokenEndpoint() {
        var environment = environment(Map.of(
                "GOOGLE_CLIENT_ID", "env-test.apps.googleusercontent.com",
                "GOOGLE_CLIENT_SECRET", "test-only",
                "GOOGLE_REDIRECT_URI", CALLBACK,
                "GOOGLE_TOKEN_URI", "https://example.test/token"));
        assertThatThrownBy(() -> configuration.googleClientRegistration(
                temporary.resolve("absent.json"), "", "", environment, JsonMapper.builder().build()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("GOOGLE_TOKEN_URI");
    }

    private StandardEnvironment environment(Map<String, Object> values) {
        var environment = new StandardEnvironment();
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().addLast(new MapPropertySource("local", values));
        return environment;
    }

    private Path localJson() throws IOException {
        return Files.writeString(temporary.resolve("web.json"), """
                {"web":{"client_id":"fallback-test.apps.googleusercontent.com",
                "client_secret":"fallback-test-only","redirect_uris":["%s"]}}
                """.formatted(CALLBACK));
    }
}
