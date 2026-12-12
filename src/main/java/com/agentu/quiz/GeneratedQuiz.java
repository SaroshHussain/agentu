package com.agentu.quiz;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

record GeneratedQuiz(List<Question> questions) {

    GeneratedQuiz {
        if (questions == null || questions.isEmpty() || questions.size() > 5
                || questions.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("A quiz must contain between one and five questions");
        }
        questions = List.copyOf(questions);
    }

    record Question(String prompt, List<String> options, Integer correctOptionIndex, String explanation) {

        Question {
            if (prompt == null || prompt.isBlank() || prompt.length() > 2000
                    || explanation == null || explanation.isBlank() || explanation.length() > 2000
                    || options == null || options.size() < 2 || options.size() > 6
                    || correctOptionIndex == null || correctOptionIndex < 0 || correctOptionIndex >= options.size()
                    || options.stream().anyMatch(option -> option == null || option.isBlank() || option.length() > 2000)) {
                throw new IllegalArgumentException("Incomplete generated quiz question");
            }
            options = options.stream().map(String::strip).toList();
            long distinctOptions = options.stream().map(option -> option.toLowerCase(Locale.ROOT)).distinct().count();
            if (distinctOptions != options.size()) {
                throw new IllegalArgumentException("A quiz question must have distinct options");
            }
        }
    }
}
