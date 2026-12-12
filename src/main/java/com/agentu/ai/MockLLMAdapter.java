package com.agentu.ai;

import java.util.Map;
import java.util.Objects;

import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
class MockLLMAdapter implements LLMAdapter {

    private final ObjectMapper json;

    MockLLMAdapter(ObjectMapper json) {
        this.json = json;
    }

    @Override
    public String generate(TaskType type, String prompt) {
        Objects.requireNonNull(prompt, "prompt");
        return switch (type) {
            case NOTES -> mockNotes(prompt);
            case QUIZ -> "Sample quiz question: What does high cohesion describe?";
            case SOLVE -> "Sample draft: Identify responsibilities before choosing classes.";
            case JOB_EXTRACT -> "Sample job: Java Intern at Example Labs.";
        };
    }

    private String mockNotes(String prompt) {
        int heading = prompt.indexOf(NotesStrategy.MATERIAL_HEADING);
        int start = heading < 0 ? 0 : heading + NotesStrategy.MATERIAL_HEADING.length();
        String lesson = prompt.substring(start).strip();
        String preview = lesson.substring(0, lesson.offsetByCodePoints(0, Math.min(600,
                lesson.codePointCount(0, lesson.length()))));
        return json.writeValueAsString(Map.of(
                "overview", "Sample notes from the lecture material.\n" + preview,
                "concepts", "Identify the main concepts in the excerpt above.",
                "definitions", "Write a short definition for each unfamiliar term in the excerpt.",
                "example", "Choose one idea from the excerpt and apply it in a small exercise.",
                "summary", "Review the excerpt and explain the main ideas in your own words."));
    }
}
