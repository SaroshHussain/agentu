package com.agentu.notes;

import java.util.UUID;

import com.agentu.common.persistence.LectureNotes;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotesDriveService {

    private static final Logger log = LoggerFactory.getLogger(NotesDriveService.class);

    private final EntityManager database;
    private final NotesQuery notes;
    private final DriveAdapter drive;

    NotesDriveService(EntityManager database, NotesQuery notes, DriveAdapter drive) {
        this.database = database;
        this.notes = notes;
        this.drive = drive;
    }

    @Transactional(readOnly = true)
    public SaveStatus status(UUID notesId) {
        return view(database.find(DriveSave.class, notesId));
    }

    @Transactional
    public SaveStatus save(UUID userId, UUID notesId) {
        var note = notes.findById(userId, notesId).orElseThrow(NotesNotFoundException::new);
        if (database.find(LectureNotes.class, notesId, LockModeType.PESSIMISTIC_WRITE) == null) {
            throw new NotesNotFoundException();
        }

        var save = database.find(DriveSave.class, notesId);
        if (save == null) {
            save = new DriveSave(notesId);
            database.persist(save);
        } else if (save.pdfSaved()) {
            return view(save);
        }

        try {
            String fileId = drive.saveNotes(userId, notesId, note.title(), note.content());
            if (fileId == null || fileId.isBlank()) {
                throw new IllegalStateException("Drive adapter returned no file ID");
            }
            save.markSaved(fileId);
        } catch (RuntimeException exception) {
            log.warn("Drive adapter failed for note {} ({})", notesId, exception.getClass().getSimpleName());
        }
        return view(save);
    }

    private SaveStatus view(DriveSave save) {
        if (save == null) {
            return new SaveStatus(Status.NOT_SAVED, null, null);
        }
        if (save.fileId() == null) {
            return new SaveStatus(Status.FAILED, null, "Drive save failed. Submit the request again to retry.");
        }
        var status = save.pdfSaved() ? Status.SAVED : Status.LEGACY_TEXT;
        return new SaveStatus(status, save.fileId(), null);
    }

    public enum Status {
        NOT_SAVED, FAILED, SAVED, LEGACY_TEXT
    }

    public record SaveStatus(Status status, String fileId, String error) {
    }
}
