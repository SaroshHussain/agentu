package com.agentu.ai;

import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
class MockQuizAnswer {

    private final ObjectMapper json;

    MockQuizAnswer(ObjectMapper json) {
        this.json = json;
    }

    String forPrompt(String prompt) {
        int heading = prompt.indexOf(QuizStrategy.NOTES_HEADING);
        String notes = heading < 0 ? prompt : prompt.substring(heading + QuizStrategy.NOTES_HEADING.length());
        String normalized = notes.toLowerCase(Locale.ROOT);
        if (normalized.contains("cohesion")) {
            return json.writeValueAsString(new Output(List.of(
                    new Question("What does high cohesion describe?",
                            List.of("Closely related responsibilities within a module",
                                    "Frequent communication between independent modules",
                                    "Multiple copies of the same responsibility"), 0,
                            "Cohesion describes how closely a module's responsibilities relate to each other."),
                    new Question("Which design helps keep a module cohesive?",
                            List.of("Give the module unrelated duties", "Group responsibilities that serve one purpose",
                                    "Move unrelated features into the module"), 1,
                            "A focused module groups responsibilities that contribute to a shared purpose."))));
        }
        if (normalized.contains("left join")) {
            return json.writeValueAsString(new Output(List.of(
                    new Question("Which rows does a LEFT JOIN retain?",
                            List.of("Only matching rows", "All rows from the left table", "All rows from the right table"),
                            1, "A LEFT JOIN retains all left-table rows even when there is no matching right-table row."))));
        }
        String excerpt = notes.lines().map(String::strip).filter(line -> !line.startsWith("#") && !line.isBlank())
                .findFirst().orElse("Review the lecture material.");
        excerpt = excerpt.substring(0, excerpt.offsetByCodePoints(0, Math.min(300,
                excerpt.codePointCount(0, excerpt.length()))));
        return json.writeValueAsString(new Output(List.of(new Question(
                "Which statement appears in the lecture notes?",
                List.of("The exercise should be skipped.", excerpt, "Only the lecture date is relevant."), 1,
                "The selected statement is drawn from the notes."))));
    }

    private record Output(List<Question> questions) {
    }

    private record Question(String prompt, List<String> options, int correctOptionIndex, String explanation) {
    }
}
