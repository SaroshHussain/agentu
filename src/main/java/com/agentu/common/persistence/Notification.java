package com.agentu.common.persistence;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "notifications", uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "type", "subject_id"}))
public class Notification extends PersistentEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private UserAccount user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private NotificationType type;

    @Column(name = "subject_id", nullable = false)
    private UUID subjectId;

    /**
     * Bell text. The prefixes plus the longest title, role, company and location fields stay well
     * under this limit, so a formatted message cannot fail the insert and lose a reminder.
     */
    @Column(nullable = false, length = 1000)
    private String message;

    @Column(nullable = false)
    private Instant createdAt;

    private Instant readAt;

    protected Notification() {
    }

    public Notification(
            UserAccount user,
            NotificationType type,
            UUID subjectId,
            String message,
            Instant createdAt
    ) {
        this.user = Objects.requireNonNull(user, "user");
        this.type = Objects.requireNonNull(type, "type");
        this.subjectId = Objects.requireNonNull(subjectId, "subjectId");
        this.message = Objects.requireNonNull(message, "message");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    }

    public UserAccount getUser() {
        return user;
    }

    public NotificationType getType() {
        return type;
    }

    public UUID getSubjectId() {
        return subjectId;
    }

    public String getMessage() {
        return message;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getReadAt() {
        return readAt;
    }

    /**
     * Marks this notification as read.
     *
     * <p>Precondition: {@code readAt} is when the student opened the bell list. Postcondition: the
     * first read time is kept, so opening the same notification twice does not move it.</p>
     *
     * @param readAt time the student marked the notification read
     */
    public void markRead(Instant readAt) {
        Objects.requireNonNull(readAt, "readAt");
        if (this.readAt == null) {
            this.readAt = readAt;
        }
    }
}
