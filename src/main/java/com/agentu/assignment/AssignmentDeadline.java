package com.agentu.assignment;

import java.time.Duration;
import java.time.Instant;

import com.agentu.common.persistence.AssignmentStatus;

enum AssignmentDeadline {
    PENDING, DUE_SOON, OVERDUE, SUBMITTED;

    private static final Duration DUE_SOON_WINDOW = Duration.ofHours(48);

    static AssignmentDeadline classify(AssignmentStatus status, Instant dueAt, Instant now) {
        if (status == AssignmentStatus.SUBMITTED) {
            return SUBMITTED;
        }
        if (dueAt == null) {
            return PENDING;
        }
        if (dueAt.isBefore(now)) {
            return OVERDUE;
        }
        return dueAt.isAfter(now.plus(DUE_SOON_WINDOW)) ? PENDING : DUE_SOON;
    }
}
