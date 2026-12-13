package com.agentu.notification;

import java.time.Instant;

import com.agentu.common.persistence.Notification;

/**
 * Wire model for {@code GET /api/notifications} and the mark-read route.
 *
 * <p>{@code type} is the {@code NotificationType} name from the M1 shared contract:
 * {@code NOTES_READY}, {@code QUIZ_READY}, {@code DRAFT_READY}, {@code DEADLINE_SOON} or
 * {@code NEW_JOB}. {@code subjectId} is the id of the row the message is about, so the client can
 * open the matching notes, quiz, draft, assignment or job.</p>
 */
final class NotificationDtos {

    private NotificationDtos() {
    }

    record NotificationView(
            String id,
            String type,
            String subjectId,
            String message,
            Instant createdAt,
            boolean read
    ) {
    }

    static NotificationView view(Notification notification) {
        return new NotificationView(
                notification.getId().toString(),
                notification.getType().name(),
                notification.getSubjectId().toString(),
                notification.getMessage(),
                notification.getCreatedAt(),
                notification.getReadAt() != null);
    }
}
