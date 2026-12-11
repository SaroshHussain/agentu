package com.agentu.ai;

import java.util.Objects;

import org.springframework.stereotype.Component;

@Component
class MockLLMAdapter implements LLMAdapter {

    @Override
    public String generate(TaskType type, String prompt) {
        Objects.requireNonNull(prompt, "prompt");
        return switch (type) {
            case NOTES -> "Sample notes about cohesion and coupling.";
            case QUIZ -> "Sample quiz question: What does high cohesion describe?";
            case SOLVE -> "Sample draft: Identify responsibilities before choosing classes.";
            case JOB_EXTRACT -> "Sample job: Java Intern at Example Labs.";
        };
    }
}
