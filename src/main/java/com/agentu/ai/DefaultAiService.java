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
    private final AssignmentSolutionPrompt assignmentSolutions;

    DefaultAiService(CurrentUser currentUser, AiTaskStore tasks, TaskStrategyFactory strategies, LLMAdapter llm,
                     AssignmentSolutionPrompt assignmentSolutions) {
        this.currentUser = currentUser;
        this.tasks = tasks;
        this.strategies = strategies;
        this.llm = llm;
        this.assignmentSolutions = assignmentSolutions;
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
        return run(null, type, input);
    }

    @Override
    public String run(UUID ownerId, TaskType type, String input) {
        Objects.requireNonNull(input, "input");
        if (type == TaskType.SOLVE && input.startsWith(AssignmentSolutionPrompt.PREFIX)) {
            UUID assignmentId = UUID.fromString(input.substring(AssignmentSolutionPrompt.PREFIX.length()));
            return Objects.requireNonNull(llm.generateAssignmentSolution(assignmentSolutions.prompt(ownerId, assignmentId)),
                    "AI response");
        }
        String prompt = strategies.forType(type).prompt(input);
        return Objects.requireNonNull(llm.generate(type, prompt), "AI response");
    }
}
