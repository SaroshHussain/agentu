package com.agentu.notes;

import java.util.UUID;

/** Port for saving generated notes to the user's Drive. */
public interface DriveAdapter {

    /** Save notes and return the identifier of the saved file. */
    String saveNotes(UUID userId, UUID notesId, String title, String content);
}
