package com.agentu.notes;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import com.agentu.AgentUApplication;
import com.agentu.common.event.NotesReadyEvent;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.PayloadApplicationEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import static org.assertj.core.api.Assertions.assertThat;

class NotesApiTest {

    @Test
    void generatesNotesFromBothFormatsAndRetriesDriveWithoutDuplicateUploads() throws Exception {
        var events = new CopyOnWriteArrayList<NotesReadyEvent>();
        try (var context = new SpringApplicationBuilder(AgentUApplication.class, TestBeans.class)
                .run("--server.port=0", "--spring.datasource.url=jdbc:h2:mem:notes-api",
                        "--spring.jpa.hibernate.ddl-auto=create-drop");
             var http = HttpClient.newHttpClient()) {
            context.addApplicationListener(event -> {
                if (event instanceof PayloadApplicationEvent<?> payload
                        && payload.getPayload() instanceof NotesReadyEvent ready) {
                    events.add(ready);
                }
            });
            int port = ((WebServerApplicationContext) context).getWebServer().getPort();
            var api = new Api(http, "http://localhost:" + port);
            String owner = api.signIn("notes-owner");
            String other = api.signIn("notes-other");
            assertThat(api.send("POST", "/api/sync", owner, "").statusCode()).isEqualTo(200);
            String courses = api.get("/api/courses", owner);
            List<String> designIds = JsonPath.read(courses, "$[?(@.title =~ /Software.*/)].id");
            String design = designIds.getFirst();
            List<String> databaseIds = JsonPath.read(courses, "$[?(@.title == 'Database Systems')].id");
            String databases = databaseIds.getFirst();
            String designMaterials = api.get("/api/courses/" + design + "/materials", owner);
            List<String> pdfIds = JsonPath.read(designMaterials, "$[?(@.fileName == 'cohesion-and-coupling.pdf')].id");
            List<String> textIds = JsonPath.read(designMaterials, "$[?(@.fileName == 'software-design.txt')].id");
            String pdfId = pdfIds.getFirst();
            String textId = textIds.getFirst();

            var unsupported = api.generate(textId, owner);
            assertThat(unsupported.statusCode()).isEqualTo(415);
            assertThat((String) JsonPath.read(unsupported.body(), "$.code")).isEqualTo("UNSUPPORTED_MATERIAL");
            assertThat(api.generate(pdfId, other).statusCode()).isEqualTo(404);
            var queued = api.generate(pdfId, owner);
            assertThat(queued.statusCode()).isEqualTo(202);
            String taskId = JsonPath.read(queued.body(), "$.taskId");
            assertThat((String) JsonPath.read(api.generate(pdfId, owner).body(), "$.taskId")).isEqualTo(taskId);

            String notes = api.awaitNotes(owner, 2);
            assertThat(notes).contains("responsibilities", "INNER JOIN");
            assertThat(events).hasSize(2);
            assertThat(api.get("/api/tasks/" + taskId, owner)).contains("\"status\":\"DONE\"");
            String matching = api.get("/api/notes?courseId=" + databases + "&q=inner%20join", owner);
            assertThat((List<?>) JsonPath.read(matching, "$")).hasSize(1);
            String noteId = JsonPath.read(matching, "$[0].id");
            assertThat(api.get("/api/notes/" + noteId, owner)).contains("LOCAL");
            assertThat(api.send("GET", "/api/notes/" + noteId, other, "").statusCode()).isEqualTo(404);
            String savePath = "/api/notes/" + noteId + "/save-to-drive";
            assertThat(api.send("POST", savePath, other, "").statusCode()).isEqualTo(404);
            var disconnected = api.send("POST", savePath, owner, "");
            assertThat(disconnected.statusCode()).isEqualTo(409);
            assertThat(api.send("POST", "/api/connections/drive", owner, "").statusCode()).isEqualTo(200);

            var drive = context.getBean(FailingDrive.class);
            var failedUpload = api.send("POST", savePath, owner, "");
            assertThat(failedUpload.statusCode()).isEqualTo(200);
            assertThat(failedUpload.body()).contains("\"driveStatus\":\"FAILED\"");
            assertThat(drive.calls).hasValue(3);

            var saved = api.send("POST", savePath, owner, "");
            assertThat(saved.statusCode()).isEqualTo(200);
            assertThat(saved.body()).contains("\"driveStatus\":\"SAVED\"", "fixture-drive-file");
            assertThat(api.send("POST", savePath, owner, "").body()).contains("fixture-drive-file");
            assertThat(drive.calls).hasValue(4);
        }
    }

    static class TestBeans {

        @Bean
        @Primary
        FailingDrive failingDrive() {
            return new FailingDrive();
        }
    }

    static class FailingDrive implements DriveAdapter {

        private final AtomicInteger calls = new AtomicInteger();

        @Override
        public String saveNotes(UUID userId, UUID notesId, String title, String content) {
            if (calls.incrementAndGet() <= 3) {
                throw new IllegalStateException("Temporary Drive failure");
            }
            return "fixture-drive-file";
        }
    }

    private record Api(HttpClient client, String baseUrl) {

        String signIn(String name) throws Exception {
            var response = send("POST", "/api/auth/exchange", null,
                    "{\"serverAuthCode\":\"mock-google:" + name + "@example.test\"}");
            assertThat(response.statusCode()).isEqualTo(200);
            return JsonPath.read(response.body(), "$.accessToken");
        }

        HttpResponse<String> generate(String materialId, String token) throws Exception {
            return send("POST", "/api/notes", token, "{\"materialId\":\"" + materialId + "\"}");
        }

        String awaitNotes(String token, int count) throws Exception {
            long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
            while (System.nanoTime() < deadline) {
                String notes = get("/api/notes", token);
                if (((List<?>) JsonPath.read(notes, "$")).size() == count) {
                    return notes;
                }
                Thread.sleep(50);
            }
            throw new AssertionError("Notes did not finish generating");
        }

        String get(String path, String token) throws Exception {
            var response = send("GET", path, token, "");
            assertThat(response.statusCode()).isEqualTo(200);
            return response.body();
        }

        HttpResponse<String> send(String method, String path, String token, String body) throws Exception {
            var request = HttpRequest.newBuilder(URI.create(baseUrl + path)).timeout(Duration.ofSeconds(5))
                    .header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(body));
            if (token != null) {
                request.header("Authorization", "Bearer " + token);
            }
            return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }
}
