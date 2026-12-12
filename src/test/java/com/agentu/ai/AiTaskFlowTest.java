package com.agentu.ai;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.agentu.AgentUApplication;
import com.agentu.common.persistence.AiTask;
import com.agentu.common.persistence.TaskStatus;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import static org.assertj.core.api.Assertions.assertThat;

class AiTaskFlowTest {

    private static final AtomicInteger FAILURES = new AtomicInteger();
    private static final CountDownLatch RELEASE_NOTES = new CountDownLatch(1);
    private static ConfigurableApplicationContext context;
    private static String baseUrl;

    @BeforeAll
    static void startBackend() {
        context = new SpringApplicationBuilder(AgentUApplication.class, TestAdapterConfiguration.class).run(
                "--server.port=0",
                "--spring.datasource.url=jdbc:h2:mem:ai-tasks",
                "--spring.jpa.hibernate.ddl-auto=create-drop");
        int port = ((WebServerApplicationContext) context).getWebServer().getPort();
        baseUrl = "http://localhost:" + port;
    }

    @AfterAll
    static void stopBackend() {
        if (context != null) {
            context.close();
        }
    }

    @Test
    void retriesAProviderFailureBeforeMarkingTheTaskFailed() throws InterruptedException {
        UUID taskId = context.getBean(AIService.class).submit(TaskType.SOLVE, "An assignment");

        AiTask task = awaitTerminalTask(taskId);

        assertThat(task.getStatus()).isEqualTo(TaskStatus.FAILED);
        assertThat(task.getAttempts()).isEqualTo(3);
        assertThat(FAILURES.get()).isEqualTo(3);
        assertThat(task.getError()).isNotBlank().doesNotContain("internal provider detail");
        assertThat(task.getResult()).isNull();
    }

    @Test
    void exposesProgressAndResultOnlyToTheTasksOwner() throws Exception {
        try (var client = HttpClient.newHttpClient()) {
            var owner = signIn(client, "owner@example.test");
            var otherUser = signIn(client, "other@example.test");
            UUID taskId = context.getBean(AIService.class)
                    .submit(owner.id(), TaskType.NOTES, "Lecture handout");
            String path = "/api/tasks/" + taskId;

            try {
                awaitStatus(taskId, TaskStatus.RUNNING);
                assertThat(get(client, path, null).statusCode()).isEqualTo(401);
                assertThat(get(client, path, otherUser.token()).statusCode()).isEqualTo(404);

                var running = get(client, path, owner.token());
                assertThat(running.statusCode()).isEqualTo(200);
                var body = JsonPath.parse(running.body());
                assertThat(body.read("$.status", String.class)).isEqualTo("RUNNING");
                assertThat(body.read("$.progressPercent", Integer.class)).isBetween(1, 99);
                assertThat(body.read("$.result", String.class)).isNull();

                UUID waitingId = context.getBean(AIService.class)
                        .submit(owner.id(), TaskType.QUIZ, "Study notes");
                var waiting = get(client, "/api/tasks/" + waitingId, owner.token());
                assertThat(waiting.statusCode()).isEqualTo(200);
                var queued = JsonPath.parse(waiting.body());
                assertThat(queued.read("$.status", String.class)).isEqualTo("QUEUED");
                assertThat(queued.read("$.progressPercent", Integer.class)).isZero();
            } finally {
                RELEASE_NOTES.countDown();
            }

            awaitTerminalTask(taskId);
            var done = get(client, path, owner.token());
            assertThat(done.statusCode()).isEqualTo(200);
            var body = JsonPath.parse(done.body());
            assertThat(body.read("$.status", String.class)).isEqualTo("DONE");
            assertThat(body.read("$.progressPercent", Integer.class)).isEqualTo(100);
            assertThat(body.read("$.attempts", Integer.class)).isEqualTo(1);
            assertThat(body.read("$.result", String.class)).contains("Write study notes", "Lecture handout");
        }
    }

    private static AiTask awaitTerminalTask(UUID taskId) throws InterruptedException {
        return awaitStatus(taskId, TaskStatus.DONE, TaskStatus.FAILED);
    }

    private static AiTask awaitStatus(UUID taskId, TaskStatus... statuses) throws InterruptedException {
        var factory = context.getBean(EntityManagerFactory.class);
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        var expected = Set.of(statuses);
        while (System.nanoTime() < deadline) {
            AiTask task = factory.callInTransaction(entityManager -> entityManager.find(AiTask.class, taskId));
            if (task != null && expected.contains(task.getStatus())) {
                return task;
            }
            Thread.sleep(25);
        }
        throw new AssertionError("Task " + taskId + " did not reach " + expected);
    }

    private static UserSession signIn(HttpClient client, String email) throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(URI.create(baseUrl + "/api/auth/exchange"))
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"serverAuthCode\":\"mock-google:" + email + "\"}"))
                .build();
        var response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        var body = JsonPath.parse(response.body());
        return new UserSession(UUID.fromString(body.read("$.userId", String.class)),
                body.read("$.accessToken", String.class));
    }

    private static HttpResponse<String> get(HttpClient client, String path, String token)
            throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(URI.create(baseUrl + path)).timeout(Duration.ofSeconds(5));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private record UserSession(UUID id, String token) {
    }

    static class TestAdapterConfiguration {

        @Bean
        @Primary
        LLMAdapter testAdapter() {
            return (type, prompt) -> {
                if (type == TaskType.SOLVE) {
                    FAILURES.incrementAndGet();
                    throw new IllegalStateException("internal provider detail");
                }
                if (type == TaskType.NOTES) {
                    try {
                        if (!RELEASE_NOTES.await(15, TimeUnit.SECONDS)) {
                            throw new IllegalStateException("Test did not release the notes task");
                        }
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException("Notes task interrupted", exception);
                    }
                }
                return prompt;
            };
        }
    }
}
