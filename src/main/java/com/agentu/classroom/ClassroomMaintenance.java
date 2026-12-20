package com.agentu.classroom;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import com.agentu.assignment.DeadlineReminders;
import com.agentu.auth.SettingsQuery;
import com.agentu.auth.persistence.UserAccountRepository;
import com.agentu.common.event.DeadlineSoonEvent;
import com.agentu.job.JobSyncService;
import com.agentu.notes.AutomaticNotes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class ClassroomMaintenance {

    private static final Logger log = LoggerFactory.getLogger(ClassroomMaintenance.class);
    private static final String INTERVAL = "${agentu.classroom.maintenance-interval:PT30M}";

    private final UserAccountRepository users;
    private final SettingsQuery settings;
    private final ClassroomSyncService sync;
    private final JobSyncService jobs;
    private final DeadlineReminders reminders;
    private final ApplicationEventPublisher events;
    private final AutomaticNotes automaticNotes;
    private final AtomicBoolean running = new AtomicBoolean();

    ClassroomMaintenance(UserAccountRepository users, SettingsQuery settings, ClassroomSyncService sync,
                         JobSyncService jobs, DeadlineReminders reminders, ApplicationEventPublisher events,
                         AutomaticNotes automaticNotes) {
        this.users = users;
        this.settings = settings;
        this.sync = sync;
        this.jobs = jobs;
        this.reminders = reminders;
        this.events = events;
        this.automaticNotes = automaticNotes;
    }

    @Scheduled(initialDelayString = INTERVAL, fixedDelayString = INTERVAL, scheduler = "classroomMaintenanceExecutor")
    public void run() {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        try {
            for (var user : users.findAll()) {
                processStudent(user.getId());
            }
        } finally {
            running.set(false);
        }
    }

    private void processStudent(UUID userId) {
        SettingsQuery.Settings preferences;
        try {
            preferences = settings.get(userId);
        } catch (RuntimeException failure) {
            log.warn("Could not read scheduler preferences for student {}", userId, failure);
            return;
        }

        try {
            if (preferences.autoSyncEnabled() || automaticNotes.hasEnabledCourse(userId)) {
                sync.syncIfStale(userId);
            }
        } catch (RuntimeException failure) {
            log.warn("Automatic Classroom sync failed for student {}", userId, failure);
        }

        if (preferences.autoSyncEnabled()) {
            try {
                jobs.sync(userId);
            } catch (RuntimeException failure) {
                log.warn("Automatic Gmail sync failed for student {}", userId, failure);
            }
        }

        if (preferences.deadlineRemindersEnabled()) {
            try {
                reminders.recordUpcoming(userId).forEach(this::publish);
            } catch (RuntimeException failure) {
                log.warn("Could not record deadline reminders for student {}", userId, failure);
            }
        }
    }

    private void publish(DeadlineSoonEvent event) {
        try {
            events.publishEvent(event);
        } catch (RuntimeException failure) {
            log.warn("Deadline reminder listener failed for assignment {}", event.assignmentId(), failure);
        }
    }
}
