package com.agentu.ai;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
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
@Profile("openai")
class OpenAiDraftAdapter implements LLMAdapter {

    private static final URI RESPONSES = URI.create("https://api.openai.com/v1/responses");

    private final LLMAdapter mock;
    private final String model;
    private final RestClient http;
    private final URI endpoint;

    @Autowired
    OpenAiDraftAdapter(MockLLMAdapter mock, @Value("${OPENAI_API_KEY:}") String key,
                       @Value("${OPENAI_MODEL:}") String model) {
        this(mock, key, model, RESPONSES);
    }

    OpenAiDraftAdapter(LLMAdapter mock, String key, String model, URI endpoint) {
        if (key.isBlank() || model.isBlank()) {
            throw new IllegalStateException("The openai profile requires OPENAI_API_KEY and OPENAI_MODEL");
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
                    .body(Map.of("model", model, "input", prompt, "store", false, "max_output_tokens", 4000))
                    .retrieve().body(JsonNode.class);
        } catch (RestClientException exception) {
            throw new IllegalStateException("OpenAI draft request failed");
        }
        return completedText(reply);
    }

    private String completedText(JsonNode reply) {
        if (reply == null || !"completed".equals(reply.path("status").asString(""))) {
            throw new IllegalStateException("OpenAI did not complete the draft");
        }
        var parts = new ArrayList<String>();
        for (var output : reply.path("output")) {
            if (!"message".equals(output.path("type").asString(""))) {
                continue;
            }
            for (var content : output.path("content")) {
                if ("output_text".equals(content.path("type").asString(""))) {
                    String text = content.path("text").asString("");
                    if (!text.isBlank()) {
                        parts.add(text);
                    }
                }
            }
        }
        if (parts.isEmpty()) {
            throw new IllegalStateException("OpenAI returned no draft text");
        }
        return String.join("\n\n", parts);
    }
}
