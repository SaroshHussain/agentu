package com.agentu.job;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Port for reading email that may contain job listings. */
public interface GmailAdapter {

    List<Message> listMessages(UUID userId);

    record Message(String externalId, String subject, String body, Instant receivedAt, String sender) {
        public Message(String externalId, String subject, String body, Instant receivedAt) {
            this(externalId, subject, body, receivedAt, null);
        }
    }
}
