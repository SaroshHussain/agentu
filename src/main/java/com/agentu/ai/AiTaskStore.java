package com.agentu.ai;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.agentu.common.persistence.AiTask;
import com.agentu.common.persistence.TaskStatus;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class AiTaskStore {

    private static final int MAX_ATTEMPTS = 3;
    private static final int PROGRESS_PER_ATTEMPT = 100 / (MAX_ATTEMPTS + 1);

    private final AiTaskRepository tasks;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    AiTaskStore(AiTaskRepository tasks, Clock clock, ApplicationEventPublisher events) {
        this.tasks = tasks;
        this.clock = clock;
        this.events = events;
    }

    @Transactional
    public UUID enqueue(UUID ownerId, TaskType type, String input) {
        return tasks.save(new AiTask(ownerId, type, input, Instant.now(clock))).getId();
    }

    @Transactional(readOnly = true)
    public Optional<AiTask> findForOwner(UUID id, UUID ownerId) {
        return tasks.findByIdAndOwnerId(id, ownerId);
    }

    @Transactional
    public Optional<Work> claimNext() {
        return tasks.findFirstByStatusOrderByCreatedAtAscIdAsc(TaskStatus.QUEUED).map(task -> {
            task.start((task.getAttempts() + 1) * PROGRESS_PER_ATTEMPT);
            return new Work(task.getId(), task.getType(), task.getInput());
        });
    }

    @Transactional
    public void complete(UUID id, String result) {
        var task = tasks.findById(id).orElseThrow();
        if (task.getStatus() == TaskStatus.RUNNING) {
            task.complete(result);
            events.publishEvent(new AiTaskCompletedEvent(id, task.getType(), result));
        }
    }

    @Transactional
    public void recordFailure(UUID id) {
        var task = tasks.findById(id).orElseThrow();
        if (task.getStatus() == TaskStatus.RUNNING) {
            task.retryOrFail(MAX_ATTEMPTS, "AI generation failed. Please try again.");
        }
    }

    @Transactional
    public void recoverInterruptedTasks() {
        for (AiTask task : tasks.findAllByStatus(TaskStatus.RUNNING)) {
            task.retryOrFail(MAX_ATTEMPTS, "AI generation was interrupted. Please try again.");
        }
    }

    record Work(UUID id, TaskType type, String input) {
    }
}
