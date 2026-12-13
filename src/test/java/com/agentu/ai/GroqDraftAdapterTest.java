package com.agentu.ai;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GroqDraftAdapterTest {

    @Test
    void sendsAssignmentTextToGroqAndRejectsIncompleteDrafts() throws Exception {
        var request = new AtomicReference<JsonNode>();
        var authorization = new AtomicReference<String>();
        var reply = new AtomicReference<>("""
                {"choices":[{"finish_reason":"stop","message":{"role":"assistant","content":"Draft answer\\nStep-by-step explanation"}}]}
                """);
        var json = new ObjectMapper();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/openai/v1/chat/completions", exchange -> {
            try (exchange) {
                authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
                request.set(json.readTree(exchange.getRequestBody().readAllBytes()));
                byte[] response = reply.get().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, response.length);
                exchange.getResponseBody().write(response);
            }
        });
        server.start();
        try {
            var endpoint = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/openai/v1/chat/completions");
            var adapter = new GroqDraftAdapter((type, prompt) -> "mock notes", "fixture-key", "fixture-model", endpoint);
            assertThat(adapter.generate(TaskType.QUIZ, "quiz")).isEqualTo("mock notes");
            assertThat(request.get()).isNull();
            assertThat(adapter.generate(TaskType.NOTES, "Lecture: Android lifecycle"))
                    .isEqualTo("Draft answer\nStep-by-step explanation");
            assertThat(request.get().path("messages").path(0).path("content").asString())
                    .isEqualTo("Lecture: Android lifecycle");

            String prompt = "Assignment instructions\nAttachment text";
            assertThat(adapter.generate(TaskType.SOLVE, prompt)).isEqualTo("Draft answer\nStep-by-step explanation");
            assertThat(authorization.get()).isEqualTo("Bearer fixture-key");
            assertThat(request.get().path("model").asString()).isEqualTo("fixture-model");
            var message = request.get().path("messages").path(0);
            assertThat(message.path("role").asString()).isEqualTo("user");
            assertThat(message.path("content").asString()).isEqualTo(prompt);
            assertThat(request.get().path("max_completion_tokens").asInt()).isEqualTo(4000);

            reply.set("""
                    {"choices":[{"finish_reason":"length","message":{"role":"assistant","content":"Partial draft"}}]}
                    """);
            assertThatThrownBy(() -> adapter.generate(TaskType.SOLVE, prompt)).isInstanceOf(IllegalStateException.class);
        } finally {
            server.stop(0);
        }
    }
}
