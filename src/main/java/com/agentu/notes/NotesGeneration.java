package com.agentu.notes;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "notes_generation")
class NotesGeneration {

    @Id
    private UUID materialId;

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false, unique = true)
    private UUID taskId;

    private UUID noteId;

    protected NotesGeneration() {
    }

    NotesGeneration(UUID materialId, UUID userId, UUID taskId) {
        this.materialId = materialId;
        this.userId = userId;
        this.taskId = taskId;
    }

    UUID userId() {
        return userId;
    }

    UUID taskId() {
        return taskId;
    }

    UUID noteId() {
        return noteId;
    }

    void complete(UUID noteId) {
        this.noteId = noteId;
    }

    void retry(UUID taskId) {
        this.taskId = taskId;
    }
}
