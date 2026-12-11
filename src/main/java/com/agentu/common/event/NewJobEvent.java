package com.agentu.common.event;

import java.util.Objects;
import java.util.UUID;

public record NewJobEvent(UUID userId, UUID jobId) {

    public NewJobEvent {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(jobId, "jobId");
    }
}
