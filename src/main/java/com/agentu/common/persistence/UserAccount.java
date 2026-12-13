package com.agentu.common.persistence;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "user_accounts")
public class UserAccount extends PersistentEntity {

    @Column(nullable = false, unique = true)
    private String email;

    @Column(nullable = false)
    private String displayName;

    private Instant classroomSyncedAt;

    protected UserAccount() {
    }

    public UserAccount(String email, String displayName) {
        this.email = Objects.requireNonNull(email, "email");
        this.displayName = Objects.requireNonNull(displayName, "displayName");
    }

    public Instant getClassroomSyncedAt() {
        return classroomSyncedAt;
    }

    public void markClassroomSynced(Instant at) {
        // Keep the revision distinct even when two refreshes use the same clock tick.
        Instant timestamp = at.truncatedTo(ChronoUnit.MILLIS);
        classroomSyncedAt = classroomSyncedAt == null || timestamp.isAfter(classroomSyncedAt)
                ? timestamp : classroomSyncedAt.plusMillis(1);
    }

    public String getEmail() {
        return email;
    }

    public String getDisplayName() {
        return displayName;
    }
}
