package com.agentu.common.persistence;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

import com.agentu.ai.TaskType;

@Entity
@Table(name = "ai_tasks", indexes = @Index(name = "ai_tasks_queue_idx", columnList = "status, created_at, id"))
public class AiTask extends PersistentEntity {

    @Column(updatable = false)
    private UUID ownerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private TaskType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private TaskStatus status;

    @Lob
    @Column(nullable = false)
    private String input;

    @Lob
    private String result;

    @Lob
    private String error;

    @Column(nullable = false)
    private int progressPercent;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected AiTask() {
    }

    public AiTask(TaskType type, String input, Instant createdAt) {
        this.type = Objects.requireNonNull(type, "type");
        this.status = TaskStatus.QUEUED;
        this.input = Objects.requireNonNull(input, "input");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    }

    public AiTask(UUID ownerId, TaskType type, String input, Instant createdAt) {
        this(type, input, createdAt);
        this.ownerId = Objects.requireNonNull(ownerId, "ownerId");
    }

    public void start(int progressPercent) {
        status = TaskStatus.RUNNING;
        attempts++;
        this.progressPercent = progressPercent;
    }

    public void complete(String result) {
        this.result = Objects.requireNonNull(result, "result");
        status = TaskStatus.DONE;
        progressPercent = 100;
    }

    public void retryOrFail(int maxAttempts, String failureMessage) {
        if (attempts < maxAttempts) {
            status = TaskStatus.QUEUED;
            return;
        }
        error = Objects.requireNonNull(failureMessage, "failureMessage");
        status = TaskStatus.FAILED;
    }

    public UUID getOwnerId() {
        return ownerId;
    }

    public TaskType getType() {
        return type;
    }

    public TaskStatus getStatus() {
        return status;
    }

    public String getInput() {
        return input;
    }

    public String getResult() {
        return result;
    }

    public String getError() {
        return error;
    }

    public int getProgressPercent() {
        return progressPercent;
    }

    public int getAttempts() {
        return attempts;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
