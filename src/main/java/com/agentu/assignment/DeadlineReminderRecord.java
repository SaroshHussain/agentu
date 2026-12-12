package com.agentu.assignment;

import java.util.UUID;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "assignment_deadline_reminders")
class DeadlineReminderRecord {

    @Id
    private UUID assignmentId;

    protected DeadlineReminderRecord() {
    }

    DeadlineReminderRecord(UUID assignmentId) {
        this.assignmentId = assignmentId;
    }
}
