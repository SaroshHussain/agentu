package com.agentu.notes;

import java.util.UUID;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "notes_drive_saves")
class DriveSave {

    @Id
    private UUID notesId;

    private String fileId;

    protected DriveSave() {
    }

    DriveSave(UUID notesId) {
        this.notesId = notesId;
    }

    String fileId() {
        return fileId;
    }

    void markSaved(String fileId) {
        this.fileId = fileId;
    }
}
