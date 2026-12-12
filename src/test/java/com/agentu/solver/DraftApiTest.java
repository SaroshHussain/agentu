package com.agentu.solver;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import com.agentu.AgentUApplication;
import com.agentu.common.event.DraftReadyEvent;
import com.agentu.common.persistence.Assignment;
import com.agentu.common.persistence.AssignmentStatus;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.PayloadApplicationEvent;

import static org.assertj.core.api.Assertions.assertThat;

class DraftApiTest {

    @Test
    void syncGeneratesOneOwnerScopedDraftAndManualRequestsReuseIt() throws Exception {
        var ready = new CopyOnWriteArrayList<DraftReadyEvent>();
        try (var context = new SpringApplicationBuilder(AgentUApplication.class)
                .run("--server.port=0", "--spring.datasource.url=jdbc:h2:mem:draft-api",
                        "--spring.jpa.hibernate.ddl-auto=create-drop");
             var http = HttpClient.newHttpClient()) {
            context.addApplicationListener(event -> {
                if (event instanceof PayloadApplicationEvent<?> payload
                        && payload.getPayload() instanceof DraftReadyEvent draft) {
                    ready.add(draft);
                }
            });
            var api = new Api(http, ((WebServerApplicationContext) context).getWebServer().getPort());
            String owner = api.signIn("draft-owner");
            String other = api.signIn("draft-stranger");
            assertThat(api.request("/api/sync", owner, "").statusCode()).isEqualTo(200);

            var assignments = api.request("/api/assignments", owner, null).body();
            List<String> ids = JsonPath.read(assignments, "$[?(@.title == 'Design Patterns Exercise')].id");
            String assignmentId = ids.getFirst();
            String path = "/api/assignments/" + assignmentId + "/draft";
            HttpResponse<String> draft = api.request(path, owner, null);
            long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
            while (draft.statusCode() != 200 && System.nanoTime() < deadline) {
                Thread.sleep(75);
                draft = api.request(path, owner, null);
            }
            assertThat(draft.statusCode()).isEqualTo(200);
            assertThat(draft.body()).contains("Step-by-step", "Observer pattern", "class diagram");
            String draftId = JsonPath.read(draft.body(), "$.id");
            var repeated = api.request(path, owner, "");
            assertThat(repeated.statusCode()).isEqualTo(200);
            assertThat((String) JsonPath.read(repeated.body(), "$.draftId")).isEqualTo(draftId);
            assertThat(api.request(path, other, "").statusCode()).isEqualTo(404);
            assertThat(api.request(path, other, null).statusCode()).isEqualTo(404);
            assertThat(api.request(path, null, null).statusCode()).isEqualTo(401);
            while (ready.stream().noneMatch(event -> event.draftId().toString().equals(draftId))
                    && System.nanoTime() < deadline) {
                Thread.sleep(25);
            }
            assertThat(ready.stream().filter(event -> event.draftId().toString().equals(draftId))).hasSize(1);

            var factory = context.getBean(EntityManagerFactory.class);
            UUID olderId = factory.callInTransaction(database -> {
                var existing = database.find(Assignment.class, UUID.fromString(assignmentId));
                var older = new Assignment(existing.getCourse(), "older-assignment", "Earlier assignment",
                        "Explain the example.", "Use the supplied sample.", null, AssignmentStatus.PENDING);
                database.persist(older);
                return older.getId();
            });
            var manual = api.request("/api/assignments/" + olderId + "/draft", owner, "");
            assertThat(manual.statusCode()).isEqualTo(202);
            String taskId = JsonPath.read(manual.body(), "$.taskId");
            assertThat(api.request("/api/tasks/" + taskId, owner, null).statusCode()).isEqualTo(200);
            assertThat(api.request("/api/tasks/" + taskId, other, null).statusCode()).isEqualTo(404);
        }
    }

    private record Api(HttpClient client, int port) {

        String signIn(String name) throws Exception {
            var reply = request("/api/auth/exchange", null,
                    "{\"serverAuthCode\":\"mock-google:" + name + "@example.test\"}");
            assertThat(reply.statusCode()).isEqualTo(200);
            return JsonPath.read(reply.body(), "$.accessToken");
        }

        HttpResponse<String> request(String path, String token, String body) throws Exception {
            var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                    .timeout(Duration.ofSeconds(5));
            if (token != null) {
                request.header("Authorization", "Bearer " + token);
            }
            if (body != null) {
                request.header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body));
            }
            return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }
}
