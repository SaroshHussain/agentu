package com.agentu.notes;

import com.agentu.common.event.NotesReadyEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
class NotesReadyDriveListener {

    private static final Logger log = LoggerFactory.getLogger(NotesReadyDriveListener.class);

    private final NotesDriveService drive;
    private final NotesQuery notes;

    NotesReadyDriveListener(NotesDriveService drive, NotesQuery notes) {
        this.drive = drive;
        this.notes = notes;
    }

    @EventListener
    public void save(NotesReadyEvent event) {
        if (notes.findById(event.userId(), event.notesId()).isEmpty()) {
            log.warn("Ignored Drive-save event for missing notes {}", event.notesId());
            return;
        }
        NotesDriveService.SaveStatus result = drive.save(event.userId(), event.notesId());
        if (result.status() != NotesDriveService.Status.SAVED) {
            log.warn("Automatic Drive save failed for generated notes {}", event.notesId());
        }
    }
}
