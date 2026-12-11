package com.agentu.job;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.agentu.common.sample.SampleIds;
import org.springframework.stereotype.Component;

@Component
class MockGmailAdapter implements GmailAdapter {

    @Override
    public List<Message> listMessages(UUID userId) {
        if (!SampleIds.USER.equals(userId)) {
            return List.of();
        }

        return List.of(new Message("sample-message", "Java Intern at Example Labs",
                "Java and Git. Apply at https://example.test/jobs/java-intern",
                Instant.parse("2026-12-11T10:00:00Z")));
    }
}
