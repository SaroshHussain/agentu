package com.agentu.auth;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;

import com.agentu.google.GoogleWorkspaceAccess;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.NullSecurityContextRepository;
import org.springframework.web.client.RestClient;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Configuration(proxyBeanMethods = false)
class GoogleOAuthConfiguration {

    private static final String START = "/oauth2/authorization/google";
    private static final String CALLBACK = "/login/oauth2/code/google";
    private static final Set<String> LOOPBACK = Set.of("localhost", "127.0.0.1", "[::1]");

    @Bean
    @Profile("google-oauth")
    RestClient googleWorkspaceHttp() {
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        var requests = new JdkClientHttpRequestFactory(http);
        requests.setReadTimeout(Duration.ofSeconds(10));
        return RestClient.builder().requestFactory(requests).build();
    }

    @Bean
    @Profile("google-oauth")
    GoogleWorkspaceAccess googleWorkspaceAccess(ClientRegistrationRepository registrations,
                                                RestClient googleWorkspaceHttp) {
        return new GoogleWorkspaceAccess(registrations.findByRegistrationId("google"), googleWorkspaceHttp);
    }

    @Bean
    @Profile("google-oauth")
    InMemoryClientRegistrationRepository googleClientRegistration(
            @Value("${agentu.auth.google.credentials-file:./client_secret_SpringBoot.json}") Path file,
            @Value("${agentu.auth.google.redirect-uri:}") String requestedRedirect,
            @Value("${agentu.auth.google.workspace-scopes:}") String workspaceScopes,
            ObjectMapper json) {
        try (var input = Files.newInputStream(file)) {
            var credentials = json.readValue(input, CredentialsFile.class);
            var web = credentials == null ? null : credentials.web();
            if (web == null || web.clientId() == null || !web.clientId().endsWith(".apps.googleusercontent.com")
                    || web.clientSecret() == null || web.clientSecret().isBlank() || web.redirectUris() == null) {
                throw new IllegalStateException("A Google Web OAuth client ID, secret, and redirect URI are required");
            }
            String redirect = Arrays.stream(web.redirectUris())
                    .filter(uri -> validCallback(uri) && (requestedRedirect.isBlank() || uri.equals(requestedRedirect)))
                    .findFirst().orElseThrow(() -> new IllegalStateException(
                            "Register a Google redirect URI ending in " + CALLBACK));
            var scopes = new LinkedHashSet<>(Set.of("openid", "profile", "email"));
            scopes.addAll(GoogleWorkspaceAccess.parseScopes(workspaceScopes));
            ClientRegistration google = CommonOAuth2Provider.GOOGLE.getBuilder("google")
                    .clientId(web.clientId())
                    .clientSecret(web.clientSecret())
                    .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST)
                    .scope(scopes)
                    .redirectUri(redirect)
                    .build();
            return new InMemoryClientRegistrationRepository(google);
        } catch (IOException | JacksonException exception) {
            throw new IllegalStateException("Could not read the configured Google Web OAuth credential file");
        }
    }

    @Bean
    @Profile("google-oauth")
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    SecurityFilterChain googleBrowserLogin(HttpSecurity http, SessionService sessions, ObjectMapper json,
                                          ClientRegistrationRepository registrations) throws Exception {
        var resolver = new DefaultOAuth2AuthorizationRequestResolver(registrations, "/oauth2/authorization");
        resolver.setAuthorizationRequestCustomizer(builder -> builder.additionalParameters(parameters -> {
            parameters.put("access_type", "offline");
            parameters.put("prompt", "consent");
        }));
        return http.securityMatcher(START, CALLBACK)
                .authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
                .securityContext(context -> context.securityContextRepository(new NullSecurityContextRepository()))
                .requestCache(AbstractHttpConfigurer::disable)
                .oauth2Login(google -> google
                        .authorizationEndpoint(endpoint -> endpoint.authorizationRequestResolver(resolver))
                        .authorizedClientRepository(new RequestClients())
                        .failureHandler((request, response, error) ->
                                write(response, 401, new ApiError("INVALID_GOOGLE_TOKEN",
                                        "Google sign-in did not complete.", null), json))
                        .successHandler((request, response, authentication) -> {
                            try {
                                var user = (OidcUser) authentication.getPrincipal();
                                var identity = RealGoogleIdentityVerifier.fromClaims(user.getIdToken().getClaims());
                                if (request.getAttribute(RequestClients.KEY) instanceof OAuth2AuthorizedClient client) {
                                    var access = client.getAccessToken();
                                    var refresh = client.getRefreshToken();
                                    identity = identity.withTokens(new GoogleWorkspaceAccess.Tokens(access.getTokenValue(),
                                            refresh == null ? null : refresh.getTokenValue(), access.getExpiresAt(),
                                            access.getScopes()));
                                }
                                write(response, 200, sessions.issue(identity), json);
                            } catch (ApiException error) {
                                write(response, error.status().value(), new ApiError(error.code(), error.getMessage(),
                                        null), json);
                            }
                        }))
                .build();
    }

    @Bean
    @Profile("!google-oauth")
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    SecurityFilterChain disabledGoogleBrowserLogin(HttpSecurity http) throws Exception {
        return http.securityMatcher(START, CALLBACK)
                .authorizeHttpRequests(requests -> requests.anyRequest().denyAll())
                .build();
    }

    private static boolean validCallback(String value) {
        if (value == null) {
            return false;
        }
        try {
            URI uri = URI.create(value);
            return uri.getHost() != null && CALLBACK.equals(uri.getRawPath())
                    && uri.getRawUserInfo() == null && uri.getRawQuery() == null && uri.getRawFragment() == null
                    && ("https".equals(uri.getScheme())
                        || ("http".equals(uri.getScheme()) && LOOPBACK.contains(uri.getHost())));
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private static void write(HttpServletResponse response, int status, Object body, ObjectMapper json)
            throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader("Cache-Control", "no-store");
        json.writeValue(response.getOutputStream(), body);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record CredentialsFile(WebClient web) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record WebClient(@JsonProperty("client_id") String clientId,
                             @JsonProperty("client_secret") String clientSecret,
                             @JsonProperty("redirect_uris") String[] redirectUris) {
    }

    private static class RequestClients implements OAuth2AuthorizedClientRepository {
        private static final String KEY = RequestClients.class.getName();

        @Override
        public <T extends OAuth2AuthorizedClient> T loadAuthorizedClient(
                String registrationId, Authentication principal, HttpServletRequest request) {
            return null;
        }

        @Override
        public void saveAuthorizedClient(OAuth2AuthorizedClient client, Authentication principal,
                                         HttpServletRequest request, HttpServletResponse response) {
            request.setAttribute(KEY, client);
        }

        @Override
        public void removeAuthorizedClient(String registrationId, Authentication principal,
                                           HttpServletRequest request, HttpServletResponse response) {
        }
    }
}
