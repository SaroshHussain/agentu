package com.agentu.solver;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import com.agentu.AgentUApplication;
import com.agentu.ai.LLMAdapter;
import com.agentu.assignment.AssignmentAttachment;
import com.agentu.classroom.ClassroomAdapter;
import com.agentu.common.persistence.AssignmentStatus;
import com.jayway.jsonpath.JsonPath;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import static org.assertj.core.api.Assertions.assertThat;

class AssignmentSolutionApiTest {

    @Test
    void scopesAttachmentsToOneAssignmentAndServesAnOwnerOnlyDocx() throws Exception {
        try (var context = new SpringApplicationBuilder(AgentUApplication.class, Beans.class)
                .run("--server.port=0", "--spring.datasource.url=jdbc:h2:mem:assignment-solution",
                        "--spring.jpa.hibernate.ddl-auto=create-drop");
             var http = HttpClient.newHttpClient()) {
            int port = ((WebServerApplicationContext) context).getWebServer().getPort();
            var api = new Api(http, port);
            String owner = api.signIn("solution-owner");
            String other = api.signIn("solution-other");
            assertThat(api.post("/api/sync", owner).statusCode()).isEqualTo(200);
            List<String> ids = JsonPath.read(api.get("/api/assignments", owner).body(),
                    "$[?(@.title == 'Networks lab')].id");
            String path = "/api/assignments/" + ids.getFirst();
            String detail = api.get(path, owner).body();
            assertThat(detail).contains("Instructions for networks", "network.txt").doesNotContain("other.txt");
            assertThat(api.get("/api/assignments", owner).body()).contains("Past course lab");
            context.getBean(SolutionClassroom.class).pastEnrollment.set(false);
            assertThat(api.post("/api/sync", owner).statusCode()).isEqualTo(200);
            assertThat(api.get("/api/assignments", owner).body()).doesNotContain("Past course lab");
            List<Boolean> pastCourse = JsonPath.read(api.get("/api/dashboard", owner).body(),
                    "$.courses[?(@.name == 'Past course')].active");
            assertThat(pastCourse).containsExactly(false);
            assertThat(api.get(path, other).statusCode()).isEqualTo(404);

            String solution = path + "/solution";
            assertThat(api.post(solution, owner).statusCode()).isEqualTo(200);
            assertThat(api.post(solution, other).statusCode()).isEqualTo(404);
            assertThat(api.get(solution + "/document", other).statusCode()).isEqualTo(404);

            long end = System.nanoTime() + Duration.ofSeconds(15).toNanos();
            while (!api.get(solution, owner).body().contains("\"DONE\"") && System.nanoTime() < end) {
                Thread.sleep(75);
            }
            assertThat(api.post(solution, owner).body()).contains("\"DONE\"");
            var reply = api.document(solution + "/document", owner);
            assertThat(reply.statusCode()).isEqualTo(200);
            assertThat(reply.headers().firstValue("Content-Disposition")).hasValueSatisfying(
                    value -> assertThat(value).contains("assignment-solution.docx"));
            try (var doc = new XWPFDocument(new ByteArrayInputStream(reply.body()))) {
                assertThat(doc.getParagraphs()).anySatisfy(paragraph ->
                        assertThat(paragraph.getText()).contains("Check the routing table."));
            }
        }
    }

    static class Beans {
        @Bean
        @Primary
        SolutionClassroom solutionClassroom() {
            return new SolutionClassroom();
        }

        @Bean
        @Primary
        LLMAdapter solutionModel() {
            return (type, prompt) -> {
                if (prompt.startsWith("Write a worked solution")) {
                    assertThat(prompt).contains("Source for network").doesNotContain("Source for other");
                }
                return "## Worked solution\nCheck the routing table.";
            };
        }
    }

    static class SolutionClassroom implements ClassroomAdapter {
        private final AtomicBoolean pastEnrollment = new AtomicBoolean(true);

        @Override
        public Snapshot fetch(UUID userId) {
            var courses = new java.util.ArrayList<>(List.of(new Course("net", "Networks")));
            var assignments = new java.util.ArrayList<>(List.of(task("lab", "Networks lab", "network"),
                    task("quiz", "Other lab", "other")));
            if (pastEnrollment.get()) {
                courses.add(new Course("past", "Past course"));
                assignments.add(new Assignment("past-work", "past", "Past course lab", "Old instructions",
                        null, null, AssignmentStatus.PENDING));
            }
            return new Snapshot(courses, assignments, List.of());
        }

        private Assignment task(String id, String title, String file) {
            return new Assignment(id, "net", title, "Instructions for networks", null, null,
                    AssignmentStatus.PENDING, List.of(new AssignmentAttachment(file + ".txt", "text/plain",
                            "https://drive.google.com/open?id=" + file, file)), null);
        }

        @Override
        public InputStream openMaterial(UUID userId, String id) {
            return new ByteArrayInputStream(("Source for " + id).getBytes(StandardCharsets.UTF_8));
        }
    }

    private record Api(HttpClient client, int port) {
        String signIn(String name) throws Exception {
            var response = client.send(request("/api/auth/exchange", null)
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString("{\"serverAuthCode\":\"mock-google:"
                                    + name + "@example.test\"}")).build(), HttpResponse.BodyHandlers.ofString());
            return JsonPath.read(response.body(), "$.accessToken");
        }

        HttpResponse<String> get(String path, String token) throws Exception {
            return client.send(request(path, token).GET().build(), HttpResponse.BodyHandlers.ofString());
        }

        HttpResponse<String> post(String path, String token) throws Exception {
            return client.send(request(path, token).POST(HttpRequest.BodyPublishers.noBody()).build(),
                    HttpResponse.BodyHandlers.ofString());
        }

        HttpResponse<byte[]> document(String path, String token) throws Exception {
            return client.send(request(path, token).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
        }

        private HttpRequest.Builder request(String path, String token) {
            var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                    .timeout(Duration.ofSeconds(5));
            return token == null ? request : request.header("Authorization", "Bearer " + token);
        }
    }
}
