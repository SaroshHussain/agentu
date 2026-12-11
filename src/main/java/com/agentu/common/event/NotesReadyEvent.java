package com.agentu.common.event;

import java.util.Objects;
import java.util.UUID;

public record NotesReadyEvent(UUID userId, UUID notesId) {

    public NotesReadyEvent {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(notesId, "notesId");
    }
}
