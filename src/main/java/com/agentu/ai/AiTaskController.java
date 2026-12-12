package com.agentu.ai;

import java.util.UUID;

import com.agentu.auth.ApiException;
import com.agentu.auth.CurrentUser;
import com.agentu.auth.InvalidSessionException;
import com.agentu.common.persistence.AiTask;
import com.agentu.common.persistence.TaskStatus;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
class AiTaskController {

    private final AiTaskStore tasks;
    private final CurrentUser currentUser;

    AiTaskController(AiTaskStore tasks, CurrentUser currentUser) {
        this.tasks = tasks;
        this.currentUser = currentUser;
    }

    @GetMapping("/api/tasks/{id}")
    TaskProgress progress(@PathVariable("id") UUID taskId) {
        UUID ownerId = currentUser.current()
                .orElseThrow(() -> new InvalidSessionException("A valid bearer session is required"))
                .id();
        return tasks.findForOwner(taskId, ownerId)
                .map(TaskProgress::new)
                .orElseThrow(TaskNotFoundException::new);
    }

    record TaskProgress(UUID id, TaskType type, TaskStatus status, int progressPercent, int attempts,
                        String result, String error) {

        TaskProgress(AiTask task) {
            this(task.getId(), task.getType(), task.getStatus(), task.getProgressPercent(), task.getAttempts(),
                    task.getResult(), task.getError());
        }
    }

    private static class TaskNotFoundException extends ApiException {

        TaskNotFoundException() {
            super(HttpStatus.NOT_FOUND, "TASK_NOT_FOUND", "The requested AI task does not exist");
        }
    }
}
