package com.agentu.quiz;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

final class QuizDtos {

    private QuizDtos() {
    }

    record GenerateRequest(@NotNull UUID notesId) {
    }

    record QuizView(UUID id, UUID courseId, UUID notesId, String title, Instant createdAt, List<QuestionView> questions) {
    }

    record QuestionView(UUID id, int number, String prompt, List<String> options) {
    }

    record AnswerRequest(@NotNull UUID questionId, @NotNull @PositiveOrZero Integer optionIndex) {
    }

    record SubmitRequest(@NotEmpty List<@NotNull @Valid AnswerRequest> answers) {
    }

    record Score(int correctAnswers, int totalQuestions, List<Feedback> answers) {
    }

    record Feedback(UUID questionId, int selectedOptionIndex, int correctOptionIndex, boolean correct,
                    String explanation) {
    }
}
