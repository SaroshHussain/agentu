package com.agentu.solver;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "draft_generations")
class DraftGeneration {

    @Id
    private UUID assignmentId;

    @Column(nullable = false, unique = true)
    private UUID taskId;

    protected DraftGeneration() {
    }

    DraftGeneration(UUID assignmentId, UUID taskId) {
        this.assignmentId = assignmentId;
        this.taskId = taskId;
    }

    UUID taskId() {
        return taskId;
    }

    void retry(UUID taskId) {
        this.taskId = taskId;
    }
}
