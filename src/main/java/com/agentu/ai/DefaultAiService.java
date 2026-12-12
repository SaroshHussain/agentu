package com.agentu.ai;

import java.util.Objects;
import java.util.UUID;

import com.agentu.auth.CurrentUser;
import com.agentu.auth.InvalidSessionException;
import org.springframework.stereotype.Service;

@Service
class DefaultAiService implements AIService {

    private final CurrentUser currentUser;
    private final AiTaskStore tasks;
    private final TaskStrategyFactory strategies;
    private final LLMAdapter llm;

    DefaultAiService(CurrentUser currentUser, AiTaskStore tasks, TaskStrategyFactory strategies, LLMAdapter llm) {
        this.currentUser = currentUser;
        this.tasks = tasks;
        this.strategies = strategies;
        this.llm = llm;
    }

    @Override
    public UUID submit(TaskType type, String input) {
        UUID userId = currentUser.current()
                .orElseThrow(() -> new InvalidSessionException("A valid bearer session is required"))
                .id();
        return submit(userId, type, input);
    }

    @Override
    public UUID submit(UUID userId, TaskType type, String input) {
        strategies.forType(type);
        return tasks.enqueue(userId, type, input);
    }

    @Override
    public String run(TaskType type, String input) {
        String prompt = strategies.forType(type).prompt(Objects.requireNonNull(input, "input"));
        return Objects.requireNonNull(llm.generate(type, prompt), "AI response");
    }
}
