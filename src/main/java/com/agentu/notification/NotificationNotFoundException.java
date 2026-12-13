package com.agentu.notification;

import com.agentu.auth.ApiException;
import org.springframework.http.HttpStatus;

/** Raised when a notification id is unknown, or belongs to a different student. */
class NotificationNotFoundException extends ApiException {

    NotificationNotFoundException() {
        super(HttpStatus.NOT_FOUND, "NOTIFICATION_NOT_FOUND", "The requested notification does not exist");
    }
}
