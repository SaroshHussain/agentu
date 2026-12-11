package com.agentu.common.event;

import java.util.Objects;
import java.util.UUID;

public record QuizReadyEvent(UUID userId, UUID quizId) {

    public QuizReadyEvent {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(quizId, "quizId");
    }
}
