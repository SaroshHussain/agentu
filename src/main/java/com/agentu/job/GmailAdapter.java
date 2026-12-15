package com.agentu.job;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.agentu.common.persistence.JobMessageSource;

/** Port for reading email that may contain job listings. */
public interface GmailAdapter {

    List<Message> listMessages(UUID userId);

    default Map<String, JobMessageSource> sources(UUID userId, List<String> messageIds) {
        return Map.of();
    }

    record Message(String externalId, String subject, String body, Instant receivedAt, String sender,
                   JobMessageSource source) {
        public Message {
            Objects.requireNonNull(source, "source");
        }

        public Message(String externalId, String subject, String body, Instant receivedAt, String sender) {
            this(externalId, subject, body, receivedAt, sender, JobMessageSource.EMAIL);
        }

        public Message(String externalId, String subject, String body, Instant receivedAt) {
            this(externalId, subject, body, receivedAt, null);
        }
    }
}
