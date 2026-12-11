package com.agentu.common.event;

import java.util.Objects;
import java.util.UUID;

public record NewAssignmentEvent(UUID userId, UUID assignmentId) {

    public NewAssignmentEvent {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(assignmentId, "assignmentId");
    }
}
