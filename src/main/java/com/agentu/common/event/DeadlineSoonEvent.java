package com.agentu.common.event;

import java.util.Objects;
import java.util.UUID;

public record DeadlineSoonEvent(UUID userId, UUID assignmentId) {

    public DeadlineSoonEvent {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(assignmentId, "assignmentId");
    }
}
