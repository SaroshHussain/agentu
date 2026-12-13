package com.agentu.ai;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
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
    private final boolean assignmentDrafts;
    private final String model;
    private final RestClient http;
    private final URI endpoint;

    @Autowired
    GroqDraftAdapter(MockLLMAdapter mock, @Value("${GROQ_API_KEY:${GROQ_API:}}") String key,
                       @Value("${GROQ_API_KEY_FILE:}") String keyFile,
                       @Value("${GROQ_MODEL:openai/gpt-oss-20b}") String model,
                       @Value("${agentu.ai.groq.assignment-drafts:true}") boolean assignmentDrafts) {
        this(mock, readKey(key, keyFile), model, CHAT_COMPLETIONS, assignmentDrafts);
    }

    GroqDraftAdapter(LLMAdapter mock, String key, String model, URI endpoint) {
        this(mock, key, model, endpoint, true);
    }

    private GroqDraftAdapter(LLMAdapter mock, String key, String model, URI endpoint, boolean assignmentDrafts) {
        if (key.isBlank() || model.isBlank()) {
            throw new IllegalStateException("The groq profile requires GROQ_API_KEY or GROQ_API and a nonblank model");
        }
        this.mock = mock;
        this.assignmentDrafts = assignmentDrafts;
        this.model = model;
        this.endpoint = endpoint;
        var transport = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        transport.setReadTimeout(Duration.ofSeconds(45));
        this.http = RestClient.builder().requestFactory(transport)
                .defaultHeaders(headers -> {
                    headers.setBearerAuth(key);
                    headers.set(HttpHeaders.USER_AGENT, "AgentU/1.0");
                }).build();
    }

    private static String readKey(String key, String file) {
        if (!key.isBlank() || file.isBlank()) {
            return key;
        }
        try {
            return Files.readString(Path.of(file)).strip();
        } catch (IOException failure) {
            throw new IllegalStateException("Could not read the configured Groq key file", failure);
        }
    }

    @Override
    public String generate(TaskType type, String prompt) {
        if (type != TaskType.NOTES && (type != TaskType.SOLVE || !assignmentDrafts)) {
            return mock.generate(type, prompt);
        }
        JsonNode reply;
        try {
            reply = http.post().uri(endpoint).contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("model", model, "messages", List.of(Map.of("role", "user", "content", prompt)),
                            "max_completion_tokens", 4000))
                    .retrieve().body(JsonNode.class);
        } catch (RestClientException exception) {
            throw new IllegalStateException("Groq text generation failed");
        }
        return completedText(reply);
    }

    private String completedText(JsonNode reply) {
        if (reply == null) {
            throw new IllegalStateException("Groq returned no response");
        }
        var choice = reply.path("choices").path(0);
        if (!"stop".equals(choice.path("finish_reason").asString(""))) {
            throw new IllegalStateException("Groq did not complete the response");
        }
        String draft = choice.path("message").path("content").asString("");
        if (draft.isBlank()) {
            throw new IllegalStateException("Groq returned no text");
        }
        return draft;
    }
}
