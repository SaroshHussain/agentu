package com.agentu.job;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.core.io.ClassPathResource;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Demo Gmail adapter backed by the S0 email fixtures in {@code mock/emails.json}.
 *
 * <p>The fixtures are shared by every demo account, so every signed-in student sees the same six
 * messages. A real adapter would call the Gmail API with the student's OAuth token; swapping it
 * means replacing this one class because the rest of Z2 only depends on {@link GmailAdapter}.</p>
 */
@Component
@Profile("!google-oauth")
class MockGmailAdapter implements GmailAdapter {

    private static final String FIXTURE = "mock/emails.json";

    private final List<Message> messages;

    MockGmailAdapter() {
        this.messages = loadFixtures();
    }

    @Override
    public List<Message> listMessages(UUID userId) {
        Objects.requireNonNull(userId, "userId");
        return messages;
    }

    private static List<Message> loadFixtures() {
        ObjectMapper mapper = JsonMapper.builder().build();
        try (InputStream input = new ClassPathResource(FIXTURE).getInputStream()) {
            List<Fixture> fixtures = mapper.readValue(input, new TypeReference<List<Fixture>>() {
            });
            return fixtures.stream().map(Fixture::toMessage).toList();
        } catch (IOException exception) {
            throw new IllegalStateException("Could not read the Gmail fixtures from " + FIXTURE, exception);
        }
    }

    /** Shape of one entry in {@code mock/emails.json}. */
    private record Fixture(String externalId, String subject, String body, String receivedAt) {

        Message toMessage() {
            return new Message(externalId, subject, body, Instant.parse(receivedAt));
        }
    }
}
