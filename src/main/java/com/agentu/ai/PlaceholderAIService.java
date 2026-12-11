package com.agentu.ai;

import java.util.Objects;
import java.util.UUID;

import org.springframework.stereotype.Service;

@Service
class PlaceholderAIService implements AIService {

    private final LLMAdapter llm;

    PlaceholderAIService(LLMAdapter llm) {
        this.llm = llm;
    }

    @Override
    public UUID submit(TaskType type, String input) {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(input, "input");
        // M2 replaces this placeholder with a tracked, asynchronous task.
        return UUID.randomUUID();
    }

    @Override
    public String run(TaskType type, String input) {
        return llm.generate(type, input);
    }
}
