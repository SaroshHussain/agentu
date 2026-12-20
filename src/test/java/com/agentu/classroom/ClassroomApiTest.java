package com.agentu.classroom;

import java.io.InputStream;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.agentu.AgentUApplication;
import com.agentu.common.event.NewAssignmentEvent;
import com.agentu.common.event.NewMaterialEvent;
import com.agentu.common.persistence.AssignmentStatus;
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
    void onlyNewSupportedLectureFilesInAnOptedInCourseGenerateNotesAndSaveToDrive() throws Exception {
        try (var context = new SpringApplicationBuilder(AgentUApplication.class, TestBeans.class)
                .run("--server.port=0", "--spring.datasource.url=jdbc:h2:mem:automatic-notes-api",
                        "--spring.jpa.hibernate.ddl-auto=create-drop", "--agentu.notes.automation-delay=PT0.1S");
             var http = HttpClient.newHttpClient()) {
            int port = ((WebServerApplicationContext) context).getWebServer().getPort();
            String owner = signIn(http, port, "automation-owner");
            String other = signIn(http, port, "automation-stranger");
            assertThat(request(http, port, "POST", "/api/sync", owner, "").statusCode()).isEqualTo(200);
            List<java.util.Map<String, Object>> courses = JsonPath.read(get(http, port, "/api/courses", owner), "$");
            String courseId = courses.stream().filter(c -> "Database Systems".equals(c.get("title")))
                    .findFirst().orElseThrow().get("id").toString();
            String path = "/api/courses/" + courseId + "/automatic-notes";
            assertThat(get(http, port, path, owner)).contains("\"enabled\":false", "\"runs\":[]");
            assertThat(request(http, port, "PUT", path, other, "{\"enabled\":true}").statusCode()).isEqualTo(404);
            assertThat(request(http, port, "GET", path, other, "").statusCode()).isEqualTo(404);
            assertThat(request(http, port, "PUT", path, owner, "{\"enabled\":true}").body())
                    .contains("\"enabled\":true", "\"runs\":[]");

            var source = context.getBean(UpdatedSource.class);
            source.additionalLectures.set(1);
            context.getBean(TestBeans.class).clockTime.updateAndGet(now -> now.plus(Duration.ofHours(5)));
            context.getBean(ClassroomMaintenance.class).run();
            assertThat(get(http, port, path, owner)).contains("New lecture 1");
            assertThat(request(http, port, "POST", "/api/sync", owner, "").statusCode()).isEqualTo(200);
            long end = System.nanoTime() + Duration.ofSeconds(20).toNanos();
            String state = get(http, port, path, owner);
            while (!state.contains("\"status\":\"SAVED\"") && System.nanoTime() < end) {
                Thread.sleep(100);
                state = get(http, port, path, owner);
            }
            assertThat(state).contains("\"status\":\"SAVED\"", "New lecture 1");
            assertThat((List<?>) JsonPath.read(state, "$.runs")).hasSize(1);
            assertThat((List<?>) JsonPath.read(get(http, port, "/api/dashboard", owner),
                    "$.automationRuns")).hasSize(1);
            assertThat((List<?>) JsonPath.read(get(http, port, "/api/dashboard", other),
                    "$.automationRuns")).isEmpty();
            assertThat((List<?>) JsonPath.read(get(http, port, "/api/notes", owner), "$")).hasSize(1);
            assertThat((List<?>) JsonPath.read(get(http, port, "/api/notes", other), "$")).isEmpty();

            assertThat(request(http, port, "PUT", path, owner, "{\"enabled\":false}").body())
                    .contains("\"enabled\":false");
            source.additionalLectures.set(2);
            assertThat(request(http, port, "POST", "/api/sync", owner, "").statusCode()).isEqualTo(200);
            assertThat(get(http, port, path, owner)).doesNotContain("New lecture 2");
        }
    }

    @Test
    void syncIsIdempotentAndAssignmentsAreFilteredWithinTheSignedInAccount() throws Exception {
        var events = new CopyOnWriteArrayList<Object>();
        try (var context = new SpringApplicationBuilder(AgentUApplication.class, TestBeans.class)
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
                String dashboard = get(http, port, "/api/dashboard", token);
                assertThat((List<?>) JsonPath.read(dashboard, "$.courses")).hasSize(2);
                assertThat((List<?>) JsonPath.read(dashboard, "$.assignments")).hasSize(5);
                assertThat((List<?>) JsonPath.read(dashboard, "$.materials")).hasSize(3);
                String otherDashboard = get(http, port, "/api/dashboard", other);
                assertThat((List<?>) JsonPath.read(otherDashboard, "$.courses")).isEmpty();
                assertThat((List<?>) JsonPath.read(otherDashboard, "$.assignments")).isEmpty();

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

                context.getBean(UpdatedSource.class).revised.set(true);
                assertThat(request(http, port, "POST", "/api/sync", token, "").statusCode()).isEqualTo(200);
                assertThat(events).hasSize(8);
                assertThat(get(http, port, "/api/assignments/" + assignmentId, token))
                        .contains("Revised SQL Joins Lab", "Use an outer join.", "SUBMITTED");
                assertThat(get(http, port, "/api/courses", token)).contains("Revised Database Systems");
                assertThat(get(http, port, "/api/courses/" + courseId + "/materials", token))
                        .contains("revised-joins.docx");
            }
        }
    }

    static class TestBeans {
        private final AtomicReference<Instant> clockTime = new AtomicReference<>(Instant.parse("2026-12-12T12:00:00Z"));

        @Bean
        @Primary
        Clock fixedClock() {
            return new Clock() {
                @Override
                public ZoneId getZone() {
                    return ZoneOffset.UTC;
                }

                @Override
                public Clock withZone(ZoneId zone) {
                    return Clock.fixed(instant(), zone);
                }

                @Override
                public Instant instant() {
                    return clockTime.get();
                }
            };
        }

        @Bean
        @Primary
        UpdatedSource updatedSource(MockClassroomAdapter fixture) {
            return new UpdatedSource(fixture);
        }
    }

    static class UpdatedSource implements ClassroomAdapter {

        private final ClassroomAdapter fixture;
        private final AtomicBoolean revised = new AtomicBoolean();
        private final AtomicInteger additionalLectures = new AtomicInteger();

        UpdatedSource(ClassroomAdapter fixture) {
            this.fixture = fixture;
        }

        @Override
        public Snapshot fetch(UUID userId) {
            var original = fixture.fetch(userId);
            if (!revised.get()) {
                if (additionalLectures.get() > 0) {
                    var materials = new java.util.ArrayList<>(original.materials());
                    for (int index = 1; index <= additionalLectures.get(); index++) {
                        materials.add(new Material("new-lecture-" + index, "database-systems", "New lecture " + index,
                                "lecture.txt", "text/plain", "material:lecture-" + index));
                    }
                    materials.add(new Material("assignment-file", "database-systems", "Assignment attachment",
                            "assignment.txt", "text/plain", "work:assignment"));
                    materials.add(new Material("unsupported-file", "database-systems", "Unsupported archive",
                            "lecture.zip", "application/zip", "material:archive"));
                    return new Snapshot(original.courses(), original.assignments(), materials);
                }
                return original;
            }
            return new Snapshot(
                    List.of(new Course("database-systems", "Revised Database Systems")),
                    List.of(new Assignment("db-sql-queries", "database-systems", "Revised SQL Joins Lab",
                            "Use an outer join.", null, Instant.parse("2026-12-14T12:00:00Z"),
                            AssignmentStatus.SUBMITTED)),
                    List.of(new Material("sql-joins-handout", "database-systems", "Revised SQL Joins",
                            "revised-joins.docx",
                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document")));
        }

        @Override
        public InputStream openMaterial(UUID userId, String externalMaterialId) {
            if (externalMaterialId.startsWith("new-lecture-")) {
                return new ByteArrayInputStream("An index speeds up lookups in a database."
                        .getBytes(StandardCharsets.UTF_8));
            }
            return fixture.openMaterial(userId, externalMaterialId);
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
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(body));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
