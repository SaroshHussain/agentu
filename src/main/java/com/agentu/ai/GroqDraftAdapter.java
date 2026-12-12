package com.agentu.ai;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

@Component
@Primary
@Profile("groq")
class GroqDraftAdapter implements LLMAdapter {

    private static final URI CHAT_COMPLETIONS = URI.create("https://api.groq.com/openai/v1/chat/completions");

    private final LLMAdapter mock;
    private final String model;
    private final RestClient http;
    private final URI endpoint;

    @Autowired
    GroqDraftAdapter(MockLLMAdapter mock, @Value("${GROQ_API_KEY:${GROQ_API:}}") String key,
                       @Value("${GROQ_MODEL:openai/gpt-oss-20b}") String model) {
        this(mock, key, model, CHAT_COMPLETIONS);
    }

    GroqDraftAdapter(LLMAdapter mock, String key, String model, URI endpoint) {
        if (key.isBlank() || model.isBlank()) {
            throw new IllegalStateException("The groq profile requires GROQ_API_KEY or GROQ_API and a nonblank model");
        }
        this.mock = mock;
        this.model = model;
        this.endpoint = endpoint;
        var transport = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        transport.setReadTimeout(Duration.ofSeconds(45));
        this.http = RestClient.builder().requestFactory(transport)
                .defaultHeaders(headers -> headers.setBearerAuth(key)).build();
    }

    @Override
    public String generate(TaskType type, String prompt) {
        if (type != TaskType.SOLVE) {
            return mock.generate(type, prompt);
        }
        JsonNode reply;
        try {
            reply = http.post().uri(endpoint).contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("model", model, "messages", List.of(Map.of("role", "user", "content", prompt)),
                            "max_completion_tokens", 4000))
                    .retrieve().body(JsonNode.class);
        } catch (RestClientException exception) {
            throw new IllegalStateException("Groq draft request failed");
        }
        return completedText(reply);
    }

    private String completedText(JsonNode reply) {
        if (reply == null) {
            throw new IllegalStateException("Groq returned no draft");
        }
        var choice = reply.path("choices").path(0);
        if (!"stop".equals(choice.path("finish_reason").asString(""))) {
            throw new IllegalStateException("Groq did not complete the draft");
        }
        String draft = choice.path("message").path("content").asString("");
        if (draft.isBlank()) {
            throw new IllegalStateException("Groq returned no draft text");
        }
        return draft;
    }
}
