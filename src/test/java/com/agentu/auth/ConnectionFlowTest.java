package com.agentu.auth;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Contract tests for Z1 Classroom, Gmail and Drive connections.
 *
 * <p>Connections are per user, connect and disconnect are idempotent, and an unknown service must
 * be rejected with a stable error code.</p>
 */
class ConnectionFlowTest extends ApiTestSupport {

    @Test
    void connections_startDisconnectedForANewUser() {
        String token = tokenFor(uniqueEmail());

        ApiClient.Reply reply = api.get("/api/connections", token);

        assertThat(reply.status()).isEqualTo(200);
        List<Map<String, Object>> connections = reply.list("$");
        assertThat(connections).hasSize(3);
        assertThat(connections).extracting(row -> row.get("service"))
                .containsExactlyInAnyOrder("classroom", "gmail", "drive");
        assertThat(connections).allSatisfy(row -> assertThat(row.get("connected")).isEqualTo(false));
    }

    @Test
    void connectGmail_thenListAndMeReportItConnected() {
        String token = tokenFor(uniqueEmail());

        ApiClient.Reply connect = api.post("/api/connections/gmail", "", token);

        assertThat(connect.status()).isEqualTo(200);
        assertThat(connect.text("$.connected")).isEqualTo("true");
        assertThat(connectionState(token, "gmail")).isEqualTo("true");
        assertThat(meConnectionState(token, "gmail")).isEqualTo("true");
    }

    @Test
    void disconnectGmail_isIdempotent() {
        String token = tokenFor(uniqueEmail());
        api.post("/api/connections/gmail", "", token);

        ApiClient.Reply first = api.delete("/api/connections/gmail", token);
        ApiClient.Reply second = api.delete("/api/connections/gmail", token);

        assertThat(first.status()).isEqualTo(204);
        assertThat(second.status()).isEqualTo(204);
        assertThat(connectionState(token, "gmail")).isEqualTo("false");
    }

    @Test
    void connect_acceptsTheServiceNameInAnyCase() {
        String token = tokenFor(uniqueEmail());

        ApiClient.Reply reply = api.post("/api/connections/CLASSROOM", "", token);

        assertThat(reply.status()).isEqualTo(200);
        assertThat(connectionState(token, "classroom")).isEqualTo("true");
    }

    @Test
    void connect_withUnknownService_isRejected() {
        String token = tokenFor(uniqueEmail());

        ApiClient.Reply reply = api.post("/api/connections/slack", "", token);

        assertThat(reply.status()).isEqualTo(400);
        assertThat(reply.text("$.code")).isEqualTo("UNKNOWN_SERVICE");
    }

    @Test
    void connections_requireAuthentication() {
        assertThat(api.get("/api/connections", null).status()).isEqualTo(401);
        assertThat(api.post("/api/connections/gmail", "", null).status()).isEqualTo(401);
        assertThat(api.delete("/api/connections/gmail", null).status()).isEqualTo(401);
    }

    @Test
    void connections_areScopedToTheSignedInUser() {
        String firstToken = tokenFor(uniqueEmail());
        String secondToken = tokenFor(uniqueEmail());
        api.post("/api/connections/gmail", "", firstToken);

        api.post("/api/connections/classroom", "", secondToken);

        assertThat(connectionState(firstToken, "gmail")).isEqualTo("true");
        assertThat(connectionState(firstToken, "classroom")).isEqualTo("false");
        assertThat(connectionState(secondToken, "gmail")).isEqualTo("false");
        assertThat(connectionState(secondToken, "classroom")).isEqualTo("true");
    }

    private String connectionState(String token, String service) {
        return api.get("/api/connections", token).list("$").stream()
                .filter(row -> service.equals(row.get("service")))
                .findFirst()
                .map(row -> row.get("connected").toString())
                .orElseThrow();
    }

    private String meConnectionState(String token, String service) {
        return api.get("/api/me", token).list("$.connections").stream()
                .filter(row -> service.equals(row.get("service")))
                .findFirst()
                .map(row -> row.get("connected").toString())
                .orElseThrow();
    }
}
