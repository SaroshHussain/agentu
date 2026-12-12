package com.agentu.ai;

import java.util.UUID;

/** Entry point for AI tasks used by the feature packages. */
public interface AIService {

    /** Submit work and return its tracking ID without waiting for the result. */
    UUID submit(TaskType type, String input);

    /** Submit work on behalf of a known user, for example from a domain event. */
    UUID submit(UUID userId, TaskType type, String input);

    /** Wait for the task result and return it. */
    String run(TaskType type, String input);
}
