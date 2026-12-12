package com.agentu.notes;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "notes_generations")
class NotesGeneration {

    @Id
    private UUID materialId;

    @Column(nullable = false, unique = true)
    private UUID taskId;

    protected NotesGeneration() {
    }

    NotesGeneration(UUID materialId, UUID taskId) {
        this.materialId = materialId;
        this.taskId = taskId;
    }

    UUID taskId() {
        return taskId;
    }

    UUID materialId() {
        return materialId;
    }

    void replaceTask(UUID taskId) {
        this.taskId = taskId;
    }
}
