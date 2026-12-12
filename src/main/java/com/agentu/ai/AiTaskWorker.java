package com.agentu.ai;

import java.util.UUID;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class AiTaskWorker {

    private static final Logger log = LoggerFactory.getLogger(AiTaskWorker.class);

    private final AiTaskStore tasks;
    private final AIService ai;
    private AttemptOutcome pendingWrite;

    AiTaskWorker(AiTaskStore tasks, AIService ai) {
        this.tasks = tasks;
        this.ai = ai;
    }

    @PostConstruct
    void recoverInterruptedTasks() {
        tasks.recoverInterruptedTasks();
    }

    @Scheduled(fixedDelayString = "${agentu.ai.poll-delay:250ms}", scheduler = "aiWorkerScheduler")
    void processNextTask() {
        if (pendingWrite == null) {
            var claimed = tasks.claimNext();
            if (claimed.isEmpty()) {
                return;
            }
            pendingWrite = runAttempt(claimed.get());
        }

        try {
            persistOutcome(pendingWrite);
            pendingWrite = null;
        } catch (RuntimeException failure) {
            log.warn("Could not store AI task {} outcome ({}); will retry the write",
                    pendingWrite.taskId(), failure.getClass().getSimpleName());
        }
    }

    private AttemptOutcome runAttempt(AiTaskStore.Work task) {
        try {
            return new AttemptOutcome(task.id(), ai.run(task.type(), task.input()));
        } catch (RuntimeException failure) {
            log.warn("AI task {} attempt failed ({})", task.id(), failure.getClass().getSimpleName());
            return new AttemptOutcome(task.id(), null);
        }
    }

    private void persistOutcome(AttemptOutcome outcome) {
        if (outcome.result() != null) {
            try {
                tasks.complete(outcome.taskId(), outcome.result());
                return;
            } catch (AiTaskCompletedEvent.RejectedResultException rejected) {
                log.warn("AI task {} returned an invalid result ({}).",
                        outcome.taskId(), rejected.getCause().getClass().getSimpleName());
                pendingWrite = new AttemptOutcome(outcome.taskId(), null);
            }
        }
        tasks.recordFailure(outcome.taskId());
    }

    private record AttemptOutcome(UUID taskId, String result) {
    }
}
