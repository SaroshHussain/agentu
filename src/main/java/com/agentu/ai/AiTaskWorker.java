package com.agentu.ai;

import java.util.Optional;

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
        Optional<AiTaskStore.Work> claimed = tasks.claimNext();
        if (claimed.isEmpty()) {
            return;
        }

        AiTaskStore.Work task = claimed.get();
        String result;
        try {
            result = ai.run(task.type(), task.input());
        } catch (RuntimeException failure) {
            log.warn("AI task {} attempt failed ({})", task.id(), failure.getClass().getSimpleName());
            tasks.recordFailure(task.id());
            return;
        }
        tasks.complete(task.id(), result);
    }
}
