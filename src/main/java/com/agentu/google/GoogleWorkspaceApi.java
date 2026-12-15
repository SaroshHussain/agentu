package com.agentu.google;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import com.agentu.common.persistence.ConnectionService;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

@Component
@Profile("google-oauth")
public class GoogleWorkspaceApi {
    private final GoogleWorkspaceAccess access;
    private final RestClient http;

    GoogleWorkspaceApi(GoogleWorkspaceAccess access, RestClient googleWorkspaceHttp) {
        this.access = access;
        this.http = googleWorkspaceHttp;
    }

    public boolean hasScope(UUID user, String scope) {
        return access.scopes(user).contains(scope);
    }

    public List<JsonNode> list(UUID user, ConnectionService service, String field, Function<String, URI> page) {
        List<JsonNode> items = new ArrayList<>();
        String next = "";
        do {
            JsonNode response = get(user, service, page.apply(next));
            response.path(field).forEach(items::add);
            next = response.path("nextPageToken").asText("");
        } while (!next.isEmpty());
        return items;
    }

    public JsonNode get(UUID user, ConnectionService service, URI uri, String... extraScopes) {
        return request(() -> http.get().uri(uri).headers(headers ->
                headers.setBearerAuth(access.accessToken(user, service, extraScopes))).retrieve().body(JsonNode.class));
    }

    public java.util.Optional<JsonNode> gmailMessageMetadata(UUID user, URI uri) {
        return request(() -> http.get().uri(uri).headers(headers -> headers.setBearerAuth(
                access.accessToken(user, ConnectionService.GMAIL)))
                .exchange((request, response) -> {
                    if (response.getStatusCode().value() == 404) {
                        return java.util.Optional.empty();
                    }
                    if (response.getStatusCode().value() == 401 || response.getStatusCode().value() == 403) {
                        throw new GoogleWorkspaceAccess.PermissionRequired();
                    }
                    if (!response.getStatusCode().is2xxSuccessful()) {
                        throw new GoogleWorkspaceException();
                    }
                    JsonNode metadata = response.bodyTo(JsonNode.class);
                    if (metadata == null) {
                        throw new GoogleWorkspaceException();
                    }
                    return java.util.Optional.of(metadata);
                }));
    }

    public JsonNode upload(UUID user, URI uri, MediaType type, Object body) {
        return request(() -> http.post().uri(uri)
                .headers(headers -> headers.setBearerAuth(access.accessToken(user, ConnectionService.DRIVE)))
                .contentType(type).body(body).retrieve().body(JsonNode.class));
    }

    public JsonNode updateDriveFile(UUID user, URI uri, MediaType type, Object body) {
        return request(() -> http.patch().uri(uri)
                .headers(headers -> headers.setBearerAuth(access.accessToken(user, ConnectionService.DRIVE)))
                .contentType(type).body(body).retrieve().body(JsonNode.class));
    }

    public byte[] downloadClassroomMaterial(UUID user, URI uri) {
        return request(() -> http.get().uri(uri).headers(headers -> headers.setBearerAuth(
                access.accessToken(user, ConnectionService.CLASSROOM, GoogleWorkspaceAccess.DRIVE_READ)))
                .exchange((request, response) -> {
                    if (response.getStatusCode().value() == 401 || response.getStatusCode().value() == 403) {
                        throw new GoogleWorkspaceAccess.PermissionRequired();
                    }
                    if (!response.getStatusCode().is2xxSuccessful()) {
                        throw new GoogleWorkspaceException();
                    }
                    int limit = 20 * 1024 * 1024;
                    try (var input = response.getBody()) {
                        byte[] content = input.readNBytes(limit + 1);
                        if (content.length > limit) {
                            throw new GoogleWorkspaceException();
                        }
                        return content;
                    } catch (IOException failure) {
                        throw new GoogleWorkspaceException();
                    }
                }));
    }

    private static <T> T request(java.util.function.Supplier<T> action) {
        try {
            T result = action.get();
            if (result == null) {
                throw new GoogleWorkspaceException();
            }
            return result;
        } catch (RestClientResponseException failure) {
            int status = failure.getStatusCode().value();
            if (status == 401 || status == 403) {
                throw new GoogleWorkspaceAccess.PermissionRequired();
            }
            throw new GoogleWorkspaceException();
        } catch (RestClientException failure) {
            throw new GoogleWorkspaceException();
        }
    }
}
