package com.agentu.classroom;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import com.agentu.AgentUApplication;
import com.agentu.common.event.NewAssignmentEvent;
import com.agentu.common.event.NewMaterialEvent;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.PayloadApplicationEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import static org.assertj.core.api.Assertions.assertThat;

class ClassroomApiTest {

    @Test
    void syncIsIdempotentAndAssignmentsAreFilteredWithinTheSignedInAccount() throws Exception {
        var events = new ArrayList<Object>();
        try (var context = new SpringApplicationBuilder(AgentUApplication.class, FixedClock.class)
                .run("--server.port=0", "--spring.datasource.url=jdbc:h2:mem:classroom-api",
                        "--spring.jpa.hibernate.ddl-auto=create-drop")) {
            context.addApplicationListener(event -> {
                if (event instanceof PayloadApplicationEvent<?> payload
                        && (payload.getPayload() instanceof NewAssignmentEvent
                        || payload.getPayload() instanceof NewMaterialEvent)) {
                    events.add(payload.getPayload());
                }
            });
            int port = ((WebServerApplicationContext) context).getWebServer().getPort();
            try (var http = HttpClient.newHttpClient()) {
                assertThat(request(http, port, "GET", "/api/courses", null, "").statusCode()).isEqualTo(401);
                String token = signIn(http, port, "tracker");
                String other = signIn(http, port, "another-student");

                for (int attempt = 0; attempt < 2; attempt++) {
                    assertThat(request(http, port, "POST", "/api/sync", token, "").statusCode()).isEqualTo(200);
                }
                assertThat(events.stream().filter(NewAssignmentEvent.class::isInstance)).hasSize(5);
                assertThat(events.stream().filter(NewMaterialEvent.class::isInstance)).hasSize(3);
                assertThat((List<?>) JsonPath.read(get(http, port, "/api/courses", token), "$")).hasSize(2);
                String assignments = get(http, port, "/api/assignments", token);
                assertThat((List<?>) JsonPath.read(assignments, "$")).hasSize(5);

                String dueSoon = get(http, port, "/api/assignments?status=due-soon", token);
                assertThat((List<?>) JsonPath.read(dueSoon, "$")).hasSize(1);
                String courseId = JsonPath.read(dueSoon, "$[0].courseId");
                String assignmentId = JsonPath.read(dueSoon, "$[0].id");
                assertThat((List<?>) JsonPath.read(get(http, port,
                        "/api/assignments?status=overdue&courseId=" + courseId, token), "$")).hasSize(1);
                assertThat((List<?>) JsonPath.read(get(http, port,
                        "/api/courses/" + courseId + "/materials", token), "$")).hasSize(1);
                assertThat((List<?>) JsonPath.read(get(http, port, "/api/assignments", other), "$")).isEmpty();
                assertThat(request(http, port, "GET", "/api/assignments/" + assignmentId, other, "")
                        .statusCode()).isEqualTo(404);
                assertThat(request(http, port, "GET", "/api/courses/" + courseId + "/materials", other, "")
                        .statusCode()).isEqualTo(404);
                assertThat(get(http, port, "/api/assignments/" + assignmentId, token)).contains("SQL Joins Lab");
                assertThat((Integer) JsonPath.read(get(http, port, "/api/assignments/summary", token),
                        "$.submitted")).isEqualTo(1);
            }
        }
    }

    static class FixedClock {

        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(Instant.parse("2026-12-12T12:00:00Z"), ZoneOffset.UTC);
        }
    }

    private String signIn(HttpClient http, int port, String student) throws Exception {
        var response = request(http, port, "POST", "/api/auth/google", null,
                "{\"serverAuthCode\":\"mock-google:" + student + "@example.test\"}");
        assertThat(response.statusCode()).isEqualTo(200);
        return JsonPath.read(response.body(), "$.accessToken");
    }

    private String get(HttpClient http, int port, String path, String token) throws Exception {
        var response = request(http, port, "GET", path, token, "");
        assertThat(response.statusCode()).isEqualTo(200);
        return response.body();
    }

    private HttpResponse<String> request(HttpClient http, int port, String method, String path,
                                         String token, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(body));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
