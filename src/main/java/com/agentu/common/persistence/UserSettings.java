package com.agentu.common.persistence;

import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "user_settings", uniqueConstraints = @UniqueConstraint(columnNames = {"user_id"}))
public class UserSettings extends PersistentEntity {

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private UserAccount user;

    @Column(nullable = false)
    private boolean autoSyncEnabled;

    @Column(nullable = false)
    private boolean deadlineRemindersEnabled;

    protected UserSettings() {
    }

    public UserSettings(UserAccount user, boolean autoSyncEnabled, boolean deadlineRemindersEnabled) {
        this.user = Objects.requireNonNull(user, "user");
        this.autoSyncEnabled = autoSyncEnabled;
        this.deadlineRemindersEnabled = deadlineRemindersEnabled;
    }

    public UserAccount getUser() {
        return user;
    }

    public boolean isAutoSyncEnabled() {
        return autoSyncEnabled;
    }

    public boolean isDeadlineRemindersEnabled() {
        return deadlineRemindersEnabled;
    }

    /**
     * Applies the two Profile and Settings switches.
     *
     * @param autoSyncEnabled whether the scheduled Classroom sync may run for this student
     * @param deadlineRemindersEnabled whether a due-soon assignment should reach the bell list
     */
    public void update(boolean autoSyncEnabled, boolean deadlineRemindersEnabled) {
        this.autoSyncEnabled = autoSyncEnabled;
        this.deadlineRemindersEnabled = deadlineRemindersEnabled;
    }
}
