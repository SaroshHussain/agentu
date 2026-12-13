package com.agentu.notification;

import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.agentu.auth.persistence.UserAccountRepository;
import com.agentu.common.persistence.Notification;
import com.agentu.common.persistence.NotificationType;
import com.agentu.common.persistence.UserAccount;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores and lists the bell-list rows.
 *
 * <p>Precondition: every method receives the id of a signed-in student. Postcondition: a student
 * can only read or mark their own rows, and one {@code (student, type, subject)} triple produces at
 * most one row even when an event is delivered twice. The database unique constraint is the
 * backstop for two listeners racing.</p>
 */
@Service
class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationRepository notifications;
    private final UserAccountRepository users;
    private final Clock clock;

    NotificationService(NotificationRepository notifications, UserAccountRepository users, Clock clock) {
        this.notifications = notifications;
        this.users = users;
        this.clock = clock;
    }

    /**
     * Lists the signed-in student's notifications, newest first.
     *
     * @param userId signed-in student
     * @return an empty list when the bell is empty
     */
    @Transactional(readOnly = true)
    List<NotificationDtos.NotificationView> list(UUID userId) {
        Objects.requireNonNull(userId, "userId");
        return notifications.findByUser_IdOrderByCreatedAtDescIdDesc(userId).stream()
                .map(NotificationDtos::view)
                .toList();
    }

    /**
     * Stores one notification unless the same event was already recorded.
     *
     * @param userId signed-in student the event belongs to
     * @param type event family
     * @param subjectId id of the row the message is about
     * @param message text shown in the bell list
     * @return the stored row, or empty when it already existed or the account disappeared
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    Optional<NotificationDtos.NotificationView> record(
            UUID userId,
            NotificationType type,
            UUID subjectId,
            String message
    ) {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(subjectId, "subjectId");
        Objects.requireNonNull(message, "message");

        if (notifications.existsByUser_IdAndTypeAndSubjectId(userId, type, subjectId)) {
            log.debug("Skipped duplicate {} notification for student {}", type, userId);
            return Optional.empty();
        }
        Optional<UserAccount> user = users.findById(userId);
        if (user.isEmpty()) {
            log.warn("Skipped {} notification because student {} no longer exists", type, userId);
            return Optional.empty();
        }

        Notification saved = notifications.save(new Notification(user.get(), type, subjectId, message, clock.instant()));
        log.info("Recorded {} notification {} for student {}", type, saved.getId(), userId);
        return Optional.of(NotificationDtos.view(saved));
    }

    /**
     * Marks one notification read. Calling it again keeps the first read time.
     *
     * @param userId signed-in student
     * @param notificationId notification to mark
     * @return the updated row
     * @throws NotificationNotFoundException when the id is unknown for this student
     */
    @Transactional
    NotificationDtos.NotificationView markRead(UUID userId, UUID notificationId) {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(notificationId, "notificationId");

        Notification notification = notifications.findByIdAndUser_Id(notificationId, userId)
                .orElseThrow(NotificationNotFoundException::new);
        notification.markRead(clock.instant());
        return NotificationDtos.view(notification);
    }
}
