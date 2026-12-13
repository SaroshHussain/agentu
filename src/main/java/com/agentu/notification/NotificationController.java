package com.agentu.notification;

import java.util.List;
import java.util.UUID;

import com.agentu.auth.CurrentUser;
import com.agentu.auth.InvalidSessionException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Z3 bell-list endpoints.
 *
 * <p>{@code GET /api/notifications} is the route in the team plan. The mark-read route is an
 * additive extension so the bell can keep unread state on the server instead of only in the
 * Android preferences. Every call is scoped to the bearer session.</p>
 */
@RestController
@RequestMapping("/api/notifications")
class NotificationController {

    private final CurrentUser currentUser;
    private final NotificationService notifications;

    NotificationController(CurrentUser currentUser, NotificationService notifications) {
        this.currentUser = currentUser;
        this.notifications = notifications;
    }

    /**
     * Lists the bell-list messages, newest first.
     *
     * @return the signed-in student's notifications
     */
    @GetMapping
    public List<NotificationDtos.NotificationView> list() {
        return notifications.list(currentUserId());
    }

    /**
     * Marks one notification read.
     *
     * @param id notification identifier
     * @return the updated notification
     */
    @PostMapping("/{id}/read")
    public NotificationDtos.NotificationView markRead(@PathVariable UUID id) {
        return notifications.markRead(currentUserId(), id);
    }

    private UUID currentUserId() {
        return currentUser.current()
                .orElseThrow(() -> new InvalidSessionException("No user is signed in"))
                .id();
    }
}
