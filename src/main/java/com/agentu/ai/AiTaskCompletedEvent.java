package com.agentu.ai;

import java.util.UUID;

/** Published inside the completion transaction so feature results can be saved atomically. */
public record AiTaskCompletedEvent(UUID taskId, TaskType type, String result) {
}
