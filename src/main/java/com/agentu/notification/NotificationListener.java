package com.agentu.notification;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.agentu.common.event.DeadlineSoonEvent;
import com.agentu.common.event.DraftReadyEvent;
import com.agentu.common.event.NewJobEvent;
import com.agentu.common.event.NotesReadyEvent;
import com.agentu.common.event.QuizReadyEvent;
import com.agentu.common.persistence.NotificationType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Turns the five events the team plan assigns to Zain into bell-list rows.
 *
 * <p>{@code AFTER_COMMIT} is used because {@code NewJobEvent} is published inside the sync
 * transaction before it commits. Listening after the commit means the job is visible when the
 * message is built. {@code fallbackExecution = true} keeps the listener working for events published
 * outside a transaction, such as the deadline reminder from the scheduler. A notification failure
 * is logged but never fails the feature that produced the event.</p>
 */
@Component
class NotificationListener {

    private static final Logger log = LoggerFactory.getLogger(NotificationListener.class);

    private final NotificationService notifications;
    private final NotificationMessages messages;

    NotificationListener(NotificationService notifications, NotificationMessages messages) {
        this.notifications = notifications;
        this.messages = messages;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onNewJob(NewJobEvent event) {
        record(event.userId(), NotificationType.NEW_JOB, event.jobId(),
                () -> messages.newJob(event.userId(), event.jobId()), "NewJobEvent");
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onNotesReady(NotesReadyEvent event) {
        record(event.userId(), NotificationType.NOTES_READY, event.notesId(),
                () -> messages.notesReady(event.userId(), event.notesId()), "NotesReadyEvent");
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onQuizReady(QuizReadyEvent event) {
        record(event.userId(), NotificationType.QUIZ_READY, event.quizId(),
                () -> messages.quizReady(event.userId(), event.quizId()), "QuizReadyEvent");
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onDraftReady(DraftReadyEvent event) {
        record(event.userId(), NotificationType.DRAFT_READY, event.draftId(),
                () -> messages.draftReady(event.userId(), event.draftId()), "DraftReadyEvent");
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onDeadlineSoon(DeadlineSoonEvent event) {
        record(event.userId(), NotificationType.DEADLINE_SOON, event.assignmentId(),
                () -> messages.deadlineSoon(event.userId(), event.assignmentId()), "DeadlineSoonEvent");
    }

    private void record(
            UUID userId,
            NotificationType type,
            UUID subjectId,
            Supplier<Optional<String>> message,
            String source
    ) {
        try {
            Optional<String> text = message.get();
            if (text.isEmpty()) {
                log.warn("Skipped {} notification for student {}: {} subject {} was not found",
                        type, userId, source, subjectId);
                return;
            }
            notifications.record(userId, type, subjectId, text.get());
        } catch (RuntimeException failure) {
            log.warn("Could not record {} notification for student {} from {}", type, userId, source, failure);
        }
    }
}
