package com.agentu.google;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.agentu.common.persistence.ConnectionService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.AbstractClientHttpRequest;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GoogleWorkspaceAccessTest {
    @Test
    void refreshesExpiredCredentialsForTheGrantOwnerAndChecksScopesBeforeCallingGoogle() {
        var client = CommonOAuth2Provider.GOOGLE.getBuilder("google")
                .clientId("agentu-test").clientSecret("test-only").build();
        var messages = URI.create("https://gmail.googleapis.com/gmail/v1/users/me/messages");
        var token = URI.create(client.getProviderDetails().getTokenUri());
        var calls = new ArrayList<URI>();
        var http = RestClient.builder().requestFactory((uri, method) -> new AbstractClientHttpRequest() {
            @Override
            public HttpMethod getMethod() {
                return method;
            }

            @Override
            public URI getURI() {
                return uri;
            }

            @Override
            protected OutputStream getBodyInternal(HttpHeaders headers) {
                return new ByteArrayOutputStream();
            }

            @Override
            protected ClientHttpResponse executeInternal(HttpHeaders headers) {
                calls.add(uri);
                if (uri.equals(token)) {
                    return response("{\"access_token\":\"new-token\",\"expires_in\":3600}");
                }
                assertThat(uri).isEqualTo(messages);
                assertThat(headers.getFirst(HttpHeaders.AUTHORIZATION)).isEqualTo("Bearer new-token");
                return response("{\"messages\":[]}");
            }
        }).build();
        var access = new GoogleWorkspaceAccess(client, http);
        var api = new GoogleWorkspaceApi(access, http);
        var owner = UUID.randomUUID();
        var otherUser = UUID.randomUUID();
        access.accept(owner, new GoogleWorkspaceAccess.Tokens("expired", "refresh",
                Instant.now().minusSeconds(60), Set.of(GoogleWorkspaceAccess.GMAIL_READ)));

        assertThatThrownBy(() -> api.get(otherUser, ConnectionService.GMAIL, messages))
                .isInstanceOf(GoogleWorkspaceAccess.PermissionRequired.class);
        assertThatThrownBy(() -> access.connect(owner, ConnectionService.DRIVE))
                .isInstanceOf(GoogleWorkspaceAccess.PermissionRequired.class);

        assertThat(calls).isEmpty();
        assertThat(api.get(owner, ConnectionService.GMAIL, messages).has("messages")).isTrue();
        access.disconnect(owner, ConnectionService.GMAIL);
        assertThatThrownBy(() -> api.get(owner, ConnectionService.GMAIL, messages))
                .isInstanceOf(GoogleWorkspaceAccess.PermissionRequired.class);
        assertThat(calls).isEqualTo(List.of(token, messages));
    }

    private static ClientHttpResponse response(String json) {
        return new ClientHttpResponse() {
            @Override
            public HttpStatus getStatusCode() {
                return HttpStatus.OK;
            }

            @Override
            public String getStatusText() {
                return "OK";
            }

            @Override
            public HttpHeaders getHeaders() {
                var headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_JSON);
                return headers;
            }

            @Override
            public InputStream getBody() {
                return new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8));
            }

            @Override
            public void close() {
            }
        };
    }
}
