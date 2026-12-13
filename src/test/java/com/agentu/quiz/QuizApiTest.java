package com.agentu.quiz;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import com.agentu.AgentUApplication;
import com.agentu.common.event.QuizReadyEvent;
import com.agentu.common.persistence.Course;
import com.agentu.common.persistence.CourseMaterial;
import com.agentu.common.persistence.LectureNotes;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.PayloadApplicationEvent;

import static org.assertj.core.api.Assertions.assertThat;

class QuizApiTest {

    @Test
    void manuallyGeneratedNotesAutomaticallyGenerateOneQuizThatOnlyItsOwnerCanReadAndScore() throws Exception {
        var events = new CopyOnWriteArrayList<QuizReadyEvent>();
        try (var context = new SpringApplicationBuilder(AgentUApplication.class)
                .run("--server.port=0", "--spring.datasource.url=jdbc:h2:mem:quiz-api",
                        "--spring.jpa.hibernate.ddl-auto=create-drop");
             var http = HttpClient.newHttpClient()) {
            var quizQuery = context.getBean(QuizQuery.class);
            context.addApplicationListener(event -> {
                if (event instanceof PayloadApplicationEvent<?> payload
                        && payload.getPayload() instanceof QuizReadyEvent ready
                        && quizQuery.findById(ready.userId(), ready.quizId()).isPresent()) {
                    events.add(ready);
                }
            });
            var api = new Api(http, ((WebServerApplicationContext) context).getWebServer().getPort());
            String owner = api.signIn("quiz-owner");
            String stranger = api.signIn("quiz-stranger");
            assertThat(api.send("/api/sync", owner, "").statusCode()).isEqualTo(200);

            List<Map<String, Object>> courses = JsonPath.read(api.send("/api/courses", owner, null).body(), "$");
            int requestedNotes = 0;
            for (Map<String, Object> course : courses) {
                String courseId = course.get("id").toString();
                List<Map<String, Object>> materials = JsonPath.read(
                        api.send("/api/courses/" + courseId + "/materials", owner, null).body(), "$");
                for (Map<String, Object> material : materials) {
                    if (List.of("application/pdf",
                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document")
                            .contains(material.get("contentType"))) {
                        var started = api.send("/api/notes", owner,
                                "{\"materialId\":\"" + material.get("id") + "\"}");
                        assertThat(started.statusCode()).isIn(200, 202);
                        requestedNotes++;
                    }
                }
            }
            assertThat(requestedNotes).isEqualTo(2);

            long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
            while (events.size() < 2 && System.nanoTime() < deadline) {
                Thread.sleep(50);
            }
            assertThat(events).hasSize(2);

            var list = api.send("/api/quizzes", owner, null);
            assertThat(list.statusCode()).isEqualTo(200);
            assertThat((List<?>) JsonPath.read(list.body(), "$")).hasSize(2);
            String courseId = JsonPath.read(list.body(), "$[0].courseId");
            String notesId = JsonPath.read(list.body(), "$[0].notesId");
            String quizId = JsonPath.read(list.body(), "$[0].id");
            String quizPath = "/api/quizzes/" + quizId;
            assertThat((List<?>) JsonPath.read(api.send("/api/quizzes?courseId=" + courseId, owner, null).body(), "$"))
                    .hasSize(1);

            String create = "{\"notesId\":\"" + notesId + "\"}";
            assertThat((String) JsonPath.read(api.send("/api/quizzes", owner, create).body(), "$.id")).isEqualTo(quizId);
            assertThat(api.send("/api/quizzes", stranger, create).statusCode()).isEqualTo(404);
            assertThat(api.send(quizPath, stranger, null).statusCode()).isEqualTo(404);

            String detail = api.send(quizPath, owner, null).body();
            assertThat(detail).doesNotContain("correctOptionIndex", "explanation");
            List<Map<String, Object>> questions = JsonPath.read(detail, "$.questions");
            assertThat(questions).isNotEmpty();
            var answers = questions.stream()
                    .map(question -> "{\"questionId\":\"" + question.get("id") + "\",\"optionIndex\":0}")
                    .toList();
            String body = "{\"answers\":[" + String.join(",", answers) + "]}";
            String scores = quizPath + "/answers";
            assertThat(api.send(scores, stranger, body).statusCode()).isEqualTo(404);
            assertThat(api.send(scores, owner, "{\"answers\":[]}").statusCode()).isEqualTo(400);
            var score = api.send(scores, owner, body);
            assertThat(score.statusCode()).isEqualTo(200);
            assertThat((Integer) JsonPath.read(score.body(), "$.totalQuestions")).isEqualTo(questions.size());
            List<Map<String, Object>> feedback = JsonPath.read(score.body(), "$.answers");
            long correct = feedback.stream().filter(answer -> answer.get("correctOptionIndex").equals(0)).count();
            assertThat((Integer) JsonPath.read(score.body(), "$.correctAnswers")).isEqualTo((int) correct);
            assertThat(events).hasSize(2);

            var factory = context.getBean(EntityManagerFactory.class);
            UUID olderNotesId = factory.callInTransaction(database -> {
                var course = database.find(Course.class, UUID.fromString(courseId));
                var material = new CourseMaterial(course, "existing-lecture", "Existing lecture",
                        "existing.pdf", "application/pdf");
                database.persist(material);
                var notes = new LectureNotes(material, "A queue processes items in arrival order.", Instant.now());
                database.persist(notes);
                return notes.getId();
            });
            var manual = api.send("/api/quizzes", owner, "{\"notesId\":\"" + olderNotesId + "\"}");
            assertThat(manual.statusCode()).isEqualTo(200);
            assertThat(manual.body()).contains(olderNotesId.toString(), "A queue processes items in arrival order.");
            assertThat(events).hasSize(3);
        }
    }

    private record Api(HttpClient client, int port) {

        String signIn(String name) throws Exception {
            var response = send("/api/auth/google", null,
                    "{\"serverAuthCode\":\"mock-google:" + name + "@example.test\"}");
            assertThat(response.statusCode()).isEqualTo(200);
            return JsonPath.read(response.body(), "$.accessToken");
        }

        HttpResponse<String> send(String path, String token, String body) throws Exception {
            var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                    .timeout(Duration.ofSeconds(10));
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
