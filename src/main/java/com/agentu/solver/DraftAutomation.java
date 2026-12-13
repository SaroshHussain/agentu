package com.agentu.solver;

import com.agentu.common.event.NewAssignmentEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Component
class DraftAutomation {

    private static final Logger log = LoggerFactory.getLogger(DraftAutomation.class);

    private final DraftService drafts;
    private final ApplicationEventPublisher events;

    DraftAutomation(DraftService drafts, ApplicationEventPublisher events) {
        this.drafts = drafts;
        this.events = events;
    }

    @Bean("taskExecutor")
    ThreadPoolTaskExecutor taskExecutor() {
        var executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.setThreadNamePrefix("assignment-draft-");
        executor.initialize();
        return executor;
    }

    @Async("taskExecutor")
    @EventListener
    public void onNewAssignment(NewAssignmentEvent event) {
        try {
            drafts.start(event.userId(), event.assignmentId());
        } catch (RuntimeException failure) {
            log.warn("Could not start automatic draft for assignment {}", event.assignmentId(), failure);
        }
    }

    @Scheduled(fixedDelayString = "${agentu.drafts.finalize-delay:250ms}")
    public void finalizeDrafts() {
        for (var assignmentId : drafts.readyAssignments()) {
            try {
                var ready = drafts.finish(assignmentId);
                if (ready != null) {
                    events.publishEvent(ready);
                }
            } catch (RuntimeException exception) {
                log.warn("Could not finalize or announce the draft for assignment {} ({})",
                        assignmentId, exception.getClass().getSimpleName());
            }
        }
    }
}
