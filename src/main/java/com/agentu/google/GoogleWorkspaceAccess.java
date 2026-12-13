package com.agentu.google;

import java.time.Instant;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.agentu.auth.ApiException;
import com.agentu.common.persistence.ConnectionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

/** Server-side grants, scoped to the verified AgentU account and held for the life of this process. */
public class GoogleWorkspaceAccess {

    private static final Logger log = LoggerFactory.getLogger(GoogleWorkspaceAccess.class);

    public static final String PREFIX = "https://www.googleapis.com/auth/";
    public static final String CLASSROOM_COURSES = PREFIX + "classroom.courses.readonly";
    public static final String CLASSROOM_WORK = PREFIX + "classroom.coursework.me.readonly";
    public static final String CLASSROOM_SUBMISSIONS = PREFIX + "classroom.student-submissions.me.readonly";
    public static final String CLASSROOM_MATERIALS = PREFIX + "classroom.courseworkmaterials.readonly";
    public static final String CLASSROOM_ANNOUNCEMENTS = PREFIX + "classroom.announcements.readonly";
    public static final String GMAIL_READ = PREFIX + "gmail.readonly";
    public static final String DRIVE_FILE = PREFIX + "drive.file";
    public static final String DRIVE_READ = PREFIX + "drive.readonly";

    private final ClientRegistration client;
    private final RestClient http;
    private final ConcurrentHashMap<UUID, Grant> grants = new ConcurrentHashMap<>();

    public GoogleWorkspaceAccess(ClientRegistration client, RestClient http) {
        this.client = client;
        this.http = http;
    }

    public void accept(UUID userId, Tokens tokens) {
        if (tokens == null || tokens.accessToken() == null || tokens.accessToken().isBlank()
                || tokens.scope().isEmpty()) {
            return;
        }
        Grant grant = grants.computeIfAbsent(userId, id -> new Grant());
        synchronized (grant) {
            if (tokens.refreshToken() != null && !tokens.refreshToken().isBlank()) {
                grant.refreshToken = tokens.refreshToken();
            }
            grant.tokens = tokens;
            grant.disabled.clear();
            log.info("Google Classroom permissions granted: courses={}, coursework={}, materials={}, announcements={}, studentSubmissions={}",
                    tokens.scope().contains(CLASSROOM_COURSES), tokens.scope().contains(CLASSROOM_WORK),
                    tokens.scope().contains(CLASSROOM_MATERIALS), tokens.scope().contains(CLASSROOM_ANNOUNCEMENTS),
                    tokens.scope().contains(CLASSROOM_SUBMISSIONS));
        }
    }

    public List<String> scopes(UUID userId) {
        Grant grant = grants.get(userId);
        if (grant == null) {
            return List.of();
        }
        synchronized (grant) {
            return grant.tokens == null ? List.of() : grant.tokens.scope().stream().sorted().toList();
        }
    }

    public boolean connected(UUID userId, ConnectionService service) {
        Grant grant = grants.get(userId);
        if (grant == null) {
            return false;
        }
        synchronized (grant) {
            return authorized(grant, service) && !grant.disabled.contains(service);
        }
    }

    public void connect(UUID userId, ConnectionService service) {
        Grant grant = requireGrant(userId);
        synchronized (grant) {
            if (!authorized(grant, service)) {
                throw new PermissionRequired();
            }
            grant.disabled.remove(service);
        }
    }

    public void disconnect(UUID userId, ConnectionService service) {
        Grant grant = grants.get(userId);
        if (grant != null) {
            synchronized (grant) {
                grant.disabled.add(service);
            }
        }
    }

    String accessToken(UUID userId, ConnectionService service, String... extraScopes) {
        Grant grant = requireGrant(userId);
        synchronized (grant) {
            requireAccess(grant, service, extraScopes);
            if (grant.tokens.expiresAt().isBefore(Instant.now().plusSeconds(30))) {
                refresh(grant);
            }
            requireAccess(grant, service, extraScopes);
            return grant.tokens.accessToken();
        }
    }

    private void refresh(Grant grant) {
        if (grant.refreshToken == null) {
            grant.tokens = null;
            throw new PermissionRequired();
        }
        var form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "refresh_token");
        form.add("client_id", client.getClientId());
        form.add("client_secret", client.getClientSecret());
        form.add("refresh_token", grant.refreshToken);
        try {
            JsonNode response = http.post().uri(client.getProviderDetails().getTokenUri())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form)
                    .retrieve().body(JsonNode.class);
            if (response == null || response.path("access_token").asText("").isBlank()) {
                throw new GoogleWorkspaceException();
            }
            var scope = new HashSet<>(grant.tokens.scope());
            if (response.hasNonNull("scope")) {
                scope.retainAll(parseScopes(response.path("scope").asText()));
            }
            String refreshToken = response.path("refresh_token").asText("");
            if (!refreshToken.isBlank()) {
                grant.refreshToken = refreshToken;
            }
            grant.tokens = new Tokens(response.path("access_token").asText(), null,
                    Instant.now().plusSeconds(response.path("expires_in").asLong(0)), scope);
        } catch (RestClientResponseException failure) {
            if (failure.getStatusCode().value() == 400 || failure.getStatusCode().value() == 401) {
                grant.tokens = null;
                grant.refreshToken = null;
                throw new PermissionRequired();
            }
            throw new GoogleWorkspaceException();
        } catch (RestClientException failure) {
            throw new GoogleWorkspaceException();
        }
    }

    private Grant requireGrant(UUID userId) {
        Grant grant = grants.get(userId);
        if (grant == null) {
            throw new PermissionRequired();
        }
        return grant;
    }

    private static void requireAccess(Grant grant, ConnectionService service, String[] extraScopes) {
        boolean allowed = service == ConnectionService.CLASSROOM
                ? grant.tokens != null && grant.tokens.scope().contains(CLASSROOM_COURSES)
                : authorized(grant, service);
        if (!allowed || grant.disabled.contains(service)
                || !grant.tokens.scope().containsAll(Arrays.asList(extraScopes))) {
            throw new PermissionRequired();
        }
    }

    private static boolean authorized(Grant grant, ConnectionService service) {
        if (grant.tokens == null) {
            return false;
        }
        var scope = grant.tokens.scope();
        return switch (service) {
            case CLASSROOM -> scope.contains(CLASSROOM_COURSES)
                    && (scope.contains(CLASSROOM_WORK) || scope.contains(CLASSROOM_SUBMISSIONS));
            case GMAIL -> scope.contains(GMAIL_READ);
            case DRIVE -> scope.contains(DRIVE_FILE);
        };
    }

    public static Set<String> parseScopes(String scope) {
        return scope == null || scope.isBlank() ? Set.of() : Set.copyOf(Arrays.asList(scope.strip().split("\\s+")));
    }

    public record Tokens(String accessToken, String refreshToken, Instant expiresAt, Set<String> scope) {
        public Tokens {
            scope = Set.copyOf(scope);
            expiresAt = expiresAt == null ? Instant.EPOCH : expiresAt;
        }

        @Override
        public String toString() {
            return "Google OAuth tokens";
        }
    }

    private static class Grant {
        private Tokens tokens;
        private String refreshToken;
        private final EnumSet<ConnectionService> disabled = EnumSet.noneOf(ConnectionService.class);
    }

    public static class PermissionRequired extends ApiException {
        public PermissionRequired() {
            super(HttpStatus.FORBIDDEN, "GOOGLE_PERMISSION_REQUIRED", "Connect this Google service and grant access.");
        }
    }
}
