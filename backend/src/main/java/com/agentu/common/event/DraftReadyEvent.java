package com.agentu.common.event;

import java.util.Objects;
import java.util.UUID;

public record DraftReadyEvent(UUID userId, UUID draftId) {

    public DraftReadyEvent {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(draftId, "draftId");
    }
}
