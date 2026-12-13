package com.agentu.ai;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;

import com.agentu.notes.NotesContent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

@Component
@Primary
@Profile("groq")
class GroqDraftAdapter implements LLMAdapter {

    private static final Logger log = LoggerFactory.getLogger(GroqDraftAdapter.class);
    private static final int CHUNK_CHARS = 6_000;
    private static final int RATE_LIMIT_RETRIES = 2;
    private static final String LECTURE_MARKER = "Lecture material:\n";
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
        return type == TaskType.NOTES ? generateNotes(prompt) : requestText(prompt, 4000);
    }

    @Override
    public String generateAssignmentSolution(String prompt) {
        return requestText(prompt, 6000);
    }

    private String generateNotes(String prompt) {
        int marker = prompt.indexOf(LECTURE_MARKER);
        int start = marker < 0 ? 0 : marker + LECTURE_MARKER.length();
        String source = prompt.substring(start);
        if (source.length() <= CHUNK_CHARS) {
            return requestText(prompt, 1800);
        }

        String instructions = prompt.substring(0, start);
        var sections = new LinkedHashMap<String, StringBuilder>();
        for (int offset = 0; offset < source.length();) {
            int end = Math.min(source.length(), offset + CHUNK_CHARS);
            if (end < source.length()) {
                int breakAt = source.lastIndexOf('\n', end - 1);
                if (breakAt > offset + CHUNK_CHARS / 2) {
                    end = breakAt + 1;
                } else if (Character.isHighSurrogate(source.charAt(end - 1))) {
                    end--;
                }
            }
            String chunk = source.substring(offset, end).strip();
            offset = end;
            if (chunk.isEmpty()) {
                continue;
            }
            String output = requestText(instructions + chunk, 1800);
            var part = NotesContent.sections(output);
            append(sections, "Overview", part.overview());
            append(sections, "Key concepts", part.concepts());
            append(sections, "Important definitions", part.definitions());
            append(sections, "Practical explanations", part.example());
            append(sections, "Final summary", part.summary());
        }
        return sections.entrySet().stream().map(entry -> "## " + entry.getKey() + "\n" + entry.getValue())
                .collect(java.util.stream.Collectors.joining("\n\n"));
    }

    private static void append(Map<String, StringBuilder> sections, String heading, String value) {
        var text = sections.computeIfAbsent(heading, ignored -> new StringBuilder());
        if (!text.isEmpty()) {
            text.append("\n\n");
        }
        text.append(value);
    }

    private String requestText(String prompt, int maxTokens) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("model", model);
        request.put("messages", List.of(Map.of("role", "user", "content", prompt)));
        request.put("max_completion_tokens", maxTokens);
        if (model.startsWith("openai/gpt-oss-") && maxTokens == 1800) {
            request.put("reasoning_effort", "low");
        }
        for (int attempt = 0; ; attempt++) {
            try {
                JsonNode reply = http.post().uri(endpoint).contentType(MediaType.APPLICATION_JSON)
                        .body(request).retrieve().body(JsonNode.class);
                return completedText(reply);
            } catch (RestClientResponseException failure) {
                int status = failure.getStatusCode().value();
                if (status != 429 || attempt == RATE_LIMIT_RETRIES) {
                    log.warn("Groq text generation returned HTTP {}", status);
                    throw new IllegalStateException("Groq text generation failed with HTTP " + status);
                }
                waitForRateLimit(failure, attempt);
            } catch (RestClientException failure) {
                log.warn("Groq text generation could not complete ({})", failure.getClass().getSimpleName());
                throw new IllegalStateException("Groq text generation failed");
            }
        }
    }

    private static void waitForRateLimit(RestClientResponseException failure, int attempt) {
        String header = failure.getResponseHeaders() == null ? null
                : failure.getResponseHeaders().getFirst(HttpHeaders.RETRY_AFTER);
        long seconds = 15L * (attempt + 1);
        if (header != null) {
            try {
                seconds = (long) Math.ceil(Double.parseDouble(header));
            } catch (NumberFormatException ignored) {
                // Use the retry delay for this attempt when the provider omits a numeric delay.
            }
        }
        seconds = Math.max(1, Math.min(seconds, 70));
        log.info("Groq is throttling note generation; retrying in {} seconds", seconds);
        try {
            Thread.sleep(Duration.ofSeconds(seconds));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Groq generation was interrupted");
        }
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
