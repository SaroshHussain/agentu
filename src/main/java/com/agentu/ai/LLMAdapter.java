package com.agentu.ai;

/** Port for the configured language model provider. */
public interface LLMAdapter {

    String generate(TaskType type, String prompt);

    default String generateAssignmentSolution(String prompt) {
        return generate(TaskType.SOLVE, prompt);
    }
}
