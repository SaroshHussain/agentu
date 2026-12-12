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

class OpenAiDraftAdapterTest {

    @Test
    void sendsAssignmentTextToResponsesAndRejectsIncompleteDrafts() throws Exception {
        var request = new AtomicReference<JsonNode>();
        var authorization = new AtomicReference<String>();
        var reply = new AtomicReference<>("""
                {"status":"completed","output":[{"type":"reasoning"},{"type":"message","content":[
                  {"type":"output_text","text":"Draft answer"},{"type":"output_text","text":"Step-by-step explanation"}
                ]}]}
                """);
        var json = new ObjectMapper();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/responses", exchange -> {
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
            var endpoint = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/v1/responses");
            var adapter = new OpenAiDraftAdapter((type, prompt) -> "mock notes", "fixture-key", "fixture-model", endpoint);
            assertThat(adapter.generate(TaskType.NOTES, "notes")).isEqualTo("mock notes");
            assertThat(request.get()).isNull();

            String prompt = "Assignment instructions\nAttachment text";
            assertThat(adapter.generate(TaskType.SOLVE, prompt)).isEqualTo("Draft answer\n\nStep-by-step explanation");
            assertThat(authorization.get()).isEqualTo("Bearer fixture-key");
            assertThat(request.get().path("model").asString()).isEqualTo("fixture-model");
            assertThat(request.get().path("input").asString()).isEqualTo(prompt);
            assertThat(request.get().path("store").asBoolean()).isFalse();

            reply.set("""
                    {"status":"incomplete","output":[{"type":"message","content":[
                      {"type":"output_text","text":"Partial draft"}
                    ]}]}
                    """);
            assertThatThrownBy(() -> adapter.generate(TaskType.SOLVE, prompt)).isInstanceOf(IllegalStateException.class);
        } finally {
            server.stop(0);
        }
    }
}
