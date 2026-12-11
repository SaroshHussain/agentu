package com.agentu.quiz;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface QuizQuery {

    List<Summary> list(UUID userId);

    Optional<Summary> findById(UUID userId, UUID quizId);

    record Summary(UUID id, UUID courseId, UUID notesId, String title, int questionCount) {
    }
}
