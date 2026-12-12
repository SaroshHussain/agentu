package com.agentu.ai;

import java.util.UUID;

/** Published inside the completion transaction so feature results can be saved atomically. */
public record AiTaskCompletedEvent(UUID taskId, TaskType type, String result) {

    /** Allows a completion listener to reject provider output and request a new attempt. */
    public static class RejectedResultException extends RuntimeException {

        public RejectedResultException(RuntimeException cause) {
            super(cause);
        }
    }
}
