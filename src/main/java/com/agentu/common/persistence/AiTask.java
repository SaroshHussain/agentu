package com.agentu.common.persistence;

import java.time.Instant;
import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

import com.agentu.ai.TaskType;

@Entity
@Table(name = "ai_tasks")
public class AiTask extends PersistentEntity {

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

    @Column(nullable = false)
    private Instant createdAt;

    protected AiTask() {
    }

    public AiTask(TaskType type, String input, Instant createdAt) {
        this.type = Objects.requireNonNull(type, "type");
        this.status = TaskStatus.QUEUED;
        this.input = Objects.requireNonNull(input, "input");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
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
