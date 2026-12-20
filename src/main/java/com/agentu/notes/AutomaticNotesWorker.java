package com.agentu.notes;

import com.agentu.google.GoogleWorkspaceAccess.PermissionRequired;
import jakarta.persistence.LockTimeoutException;
import jakarta.persistence.PessimisticLockException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Component;

@Component
class AutomaticNotesWorker {
    private static final Logger log = LoggerFactory.getLogger(AutomaticNotesWorker.class);
    private final AutomaticNotes notes;
    private final NotesDriveService drive;

    AutomaticNotesWorker(AutomaticNotes notes, NotesDriveService drive) {
        this.notes = notes;
        this.drive = drive;
    }

    @Bean(defaultCandidate = false)
    static ThreadPoolTaskScheduler automaticNotesExecutor() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setThreadNamePrefix("automatic-notes-");
        return scheduler;
    }

    @Scheduled(fixedDelayString = "${agentu.notes.automation-delay:PT15S}", scheduler = "automaticNotesExecutor")
    public void run() {
        for (AutomaticNotes.DriveWork work : notes.unsavedNotes().stream().limit(5).toList()) {
            try {
                drive.save(work.userId(), work.noteId());
            } catch (RuntimeException failure) {
                log.warn("Automatic Drive save could not finish for note {}", work.noteId());
            }
        }

        int started = 0;

        for (UUID materialId : notes.queued()) {
            try {
                if (notes.start(materialId)) {
                    if (++started == 5) {
                        return;
                    }
                }
            } catch (PermissionRequired | PessimisticLockException | LockTimeoutException | TransientDataAccessException retryLater) {
                // Leave the run queued until access returns or the database lock clears.
            } catch (RuntimeException failure) {
                log.warn("Automatic notes failed for material {} ({})", materialId, failure.getClass().getSimpleName());
                notes.markFailed(materialId);
            }
        }
    }
}
