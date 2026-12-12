package com.agentu.notes;

import java.util.UUID;

import com.agentu.auth.persistence.AccountConnectionRepository;
import com.agentu.common.persistence.AccountConnection;
import com.agentu.common.persistence.ConnectionService;
import com.agentu.common.persistence.LectureNotes.DriveStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class NotesDriveService {

    private static final Logger log = LoggerFactory.getLogger(NotesDriveService.class);
    private static final int MAX_ATTEMPTS = 3;

    private final NotesLibrary notes;
    private final AccountConnectionRepository connections;
    private final DriveAdapter drive;

    NotesDriveService(NotesLibrary notes, AccountConnectionRepository connections, DriveAdapter drive) {
        this.notes = notes;
        this.connections = connections;
        this.drive = drive;
    }

    @Transactional
    public NotesLibrary.View save(UUID userId, UUID notesId) {
        var note = notes.lock(userId, notesId);
        if (note.getDriveStatus() == DriveStatus.SAVED) {
            return notes.view(note);
        }
        boolean connected = connections.findByUser_IdAndService(userId, ConnectionService.DRIVE)
                .map(AccountConnection::isConnected)
                .orElse(false);
        if (!connected) {
            throw new NotesApiException(HttpStatus.CONFLICT, "DRIVE_NOT_CONNECTED",
                    "Connect Drive before saving lecture notes.");
        }

        var view = notes.view(note);
        String text = view.content().studyText();
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            String fileId;
            try {
                fileId = drive.saveNotes(userId, notesId, view.title(), text);
                if (fileId == null || fileId.isBlank()) {
                    throw new IllegalStateException("Drive did not return a file ID");
                }
            } catch (RuntimeException failure) {
                log.warn("Drive save attempt {} for notes {} failed ({})",
                        attempt, notesId, failure.getClass().getSimpleName());
                continue;
            }
            note.markDriveSaved(fileId);
            return notes.view(note);
        }
        note.markDriveFailed();
        return notes.view(note);
    }
}
