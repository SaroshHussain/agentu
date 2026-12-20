package com.agentu.notes;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import com.agentu.AgentUApplication;
import com.agentu.common.event.NotesReadyEvent;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.PayloadApplicationEvent;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

class NotesGenerationApiTest {

    @Test
    void syncDoesNotGenerateNotesUntilTheOwnerRequestsThem() throws Exception {
        try (var context = new SpringApplicationBuilder(AgentUApplication.class)
                .run("--server.port=0", "--spring.datasource.url=jdbc:h2:mem:s2-api",
                        "--spring.jpa.hibernate.ddl-auto=create-drop");
             var client = HttpClient.newHttpClient()) {
            var events = new CopyOnWriteArrayList<NotesReadyEvent>();
            var query = context.getBean(NotesQuery.class);
            context.addApplicationListener(event -> {
                if (event instanceof PayloadApplicationEvent<?> payload
                        && payload.getPayload() instanceof NotesReadyEvent ready
                        && query.findById(ready.userId(), ready.notesId()).isPresent()) {
                    events.add(ready);
                }
            });

            int port = ((WebServerApplicationContext) context).getWebServer().getPort();
            String token = signIn(client, port, "notes-owner");
            String other = signIn(client, port, "notes-stranger");
            assertThat(send(client, port, "/api/sync", token, "").statusCode()).isEqualTo(200);
            Thread.sleep(1500);
            assertThat((List<?>) JsonPath.read(send(client, port, "/api/notes", token, null).body(), "$")).isEmpty();
            var dashboard = send(client, port, "/api/dashboard", token, null);
            assertThat(dashboard.statusCode()).isEqualTo(200);
            assertThat(dashboard.body()).contains("\"jobs\"", "\"courses\"", "\"assignments\"",
                    "\"materials\"", "\"notes\"", "\"submitted\"");
            assertThat(send(client, port, "/api/dashboard", other, null).statusCode()).isEqualTo(200);

            List<Map<String, Object>> courses = JsonPath.read(send(client, port, "/api/courses", token, null).body(), "$");
            String databaseCourse = courses.stream().filter(c -> c.get("title").equals("Database Systems"))
                    .findFirst().orElseThrow().get("id").toString();
            String softwareCourse = courses.stream().filter(c -> !c.get("id").equals(databaseCourse))
                    .findFirst().orElseThrow().get("id").toString();
            List<Map<String, Object>> softwareMaterials = JsonPath.read(send(client, port,
                    "/api/courses/" + softwareCourse + "/materials", token, null).body(), "$");
            String unsupportedId = softwareMaterials.get(0).get("id").toString();
            int updatedMaterials = context.getBean(JdbcTemplate.class).update(
                    "update course_materials set content_type = ? where id = ?",
                    "application/zip", UUID.fromString(unsupportedId));
            assertThat(updatedMaterials).isEqualTo(1);
            var unsupported = send(client, port, "/api/notes", token,
                    "{\"materialId\":\"" + unsupportedId + "\"}");
            assertThat(unsupported.statusCode()).isEqualTo(415);
            assertThat(unsupported.body()).contains("Unsupported lecture file format");
            String docx = JsonPath.read(send(client, port, "/api/courses/" + databaseCourse + "/materials",
                    token, null).body(), "$[0].id");
            String path = "/api/notes";
            String material = "{\"materialId\":\"" + docx + "\"}";
            var first = client.sendAsync(request(port, path, token, material), HttpResponse.BodyHandlers.ofString());
            var second = client.sendAsync(request(port, path, token, material), HttpResponse.BodyHandlers.ofString());
            var started = first.get();
            assertThat(started.statusCode()).isEqualTo(202);
            String taskId = JsonPath.read(started.body(), "$.taskId");
            assertThat(started.body()).contains("\"operationId\":\"" + taskId + "\"", "\"status\":\"QUEUED\"");
            assertThat((String) JsonPath.read(second.get().body(), "$.taskId")).isEqualTo(taskId);
            assertThat(send(client, port, path, other, material).statusCode()).isEqualTo(404);
            assertThat(send(client, port, "/api/tasks/" + taskId, other, null).statusCode()).isEqualTo(404);

            long end = System.nanoTime() + Duration.ofSeconds(20).toNanos();
            while (events.isEmpty() && System.nanoTime() < end) {
                Thread.sleep(75);
            }
            assertThat(events).hasSize(1);
            assertThat(send(client, port, "/api/tasks/" + taskId, token, null).body()).contains("DONE");
            String generation = send(client, port, "/api/notes/generation?operationId=" + taskId, token, null).body();
            assertThat(generation).contains("\"status\":\"SUCCEEDED\"", "\"note\"", "\"driveStatus\":\"LOCAL\"");
            String dashboardAfterGeneration = send(client, port, "/api/dashboard", token, null).body();
            assertThat(dashboardAfterGeneration).contains("\"driveStatus\":\"LOCAL\"",
                    "\"overview\"", "\"concepts\"", "\"definitions\"", "\"example\"", "\"summary\"");
            String results = send(client, port, path + "?taskId=" + taskId + "&courseId=" + databaseCourse
                    + "&q=left%20join", token, null).body();
            assertThat(results).contains("## Overview", "## Key concepts", "## Important definitions",
                    "## Practical explanations", "## Final summary", "LEFT JOIN");
            String noteId = JsonPath.read(results, "$[0].id");
            assertThat(send(client, port, path + "/" + noteId, token, null).body())
                    .contains("\"status\":\"SAVED\"");
            assertThat(send(client, port, path + "/" + noteId, other, null).statusCode()).isEqualTo(404);
            assertThat(send(client, port, path + "/drive-retry", token, "{\"noteId\":\"" + noteId + "\"}").body())
                    .contains("\"id\":\"" + noteId + "\"", "\"driveStatus\":\"LOCAL\"");
            assertThat(send(client, port, path + "/" + noteId + "/save-to-drive", token, "").body())
                    .contains("SAVED", "sample-drive-");
            assertThat(send(client, port, path + "?taskId=" + taskId, other, null).body()).isEqualTo("[]");
            assertThat(send(client, port, "/api/sync", token, "").statusCode()).isEqualTo(200);
            assertThat((List<?>) JsonPath.read(send(client, port, path, token, null).body(), "$")).hasSize(1);
            assertThat(events).extracting(NotesReadyEvent::notesId).contains(UUID.fromString(noteId));
        }
    }

    @Test
    void automaticNotesGenerateAndSaveNewMaterialsForAnEnabledCourse() throws Exception {
        try (var context = new SpringApplicationBuilder(AgentUApplication.class)
                .run("--server.port=0", "--spring.datasource.url=jdbc:h2:mem:s2-automation",
                        "--spring.jpa.hibernate.ddl-auto=create-drop", "--agentu.notes.automation-delay=PT0.2S");
             var client = HttpClient.newHttpClient()) {
            int port = ((WebServerApplicationContext) context).getWebServer().getPort();
            String owner = signIn(client, port, "automation-owner");
            String other = signIn(client, port, "automation-stranger");
            assertThat(send(client, port, "/api/sync", owner, "").statusCode()).isEqualTo(200);

            List<Map<String, Object>> courses = JsonPath.read(
                    send(client, port, "/api/courses", owner, null).body(), "$");
            String courseId = courses.stream().filter(course -> course.get("title").equals("Software Construction and Development"))
                    .findFirst().orElseThrow().get("id").toString();
            String settings = "/api/courses/" + courseId + "/automatic-notes";
            assertThat(send(client, port, settings, owner, null).body())
                    .contains("\"enabled\":false", "\"runs\":[]");

            String enable = "{\"enabled\":true}";
            HttpRequest update = HttpRequest.newBuilder(URI.create("http://localhost:" + port + settings))
                    .timeout(Duration.ofSeconds(10))
                    .header("Authorization", "Bearer " + owner)
                    .header("Content-Type", "application/json")
                    .PUT(HttpRequest.BodyPublishers.ofString(enable))
                    .build();
            assertThat(send(client, port, settings, other, null).statusCode()).isEqualTo(404);
            assertThat(client.send(update, HttpResponse.BodyHandlers.ofString()).body())
                    .contains("\"enabled\":true", "\"runs\":[]");

            // Make the next Classroom sync import a fresh copy of the demo lecture.
            assertThat(context.getBean(JdbcTemplate.class).update("""
                    update course_materials set external_id = 'earlier-sample-material'
                    where course_id = ? and external_id = 'sample-material'
                    """, UUID.fromString(courseId))).isEqualTo(1);
            assertThat(send(client, port, "/api/sync", owner, "").statusCode()).isEqualTo(200);

            var deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
            String state;
            do {
                state = send(client, port, settings, owner, null).body();
                if (state.contains("\"status\":\"SAVED\"")) {
                    break;
                }
                Thread.sleep(100);
            } while (System.nanoTime() < deadline);
            List<Map<String, Object>> runs = JsonPath.read(state, "$.runs");
            assertThat(runs).singleElement().satisfies(run -> {
                assertThat(run.get("status")).isEqualTo("SAVED");
                assertThat(run.get("noteId")).isNotNull();
            });
            String dashboard = send(client, port, "/api/dashboard", owner, null).body();
            assertThat(dashboard).contains("\"automationRuns\":[{", "\"status\":\"SAVED\"");
        }
    }

    private String signIn(HttpClient client, int port, String student) throws Exception {
        return JsonPath.read(send(client, port, "/api/auth/google", null,
                "{\"serverAuthCode\":\"mock-google:" + student + "@example.test\"}").body(), "$.accessToken");
    }

    private HttpResponse<String> send(HttpClient client, int port, String path, String token, String body)
            throws Exception {
        return client.send(request(port, path, token, body), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest request(int port, String path, String token, String body) {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(10));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (body == null) {
            return request.GET().build();
        }
        return request.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build();
    }
}
