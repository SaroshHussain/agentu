package com.agentu.notes;

import java.util.UUID;

/** Port for saving generated notes to the user's Drive. */
public interface DriveAdapter {

    /** Save notes idempotently for a user and notes ID, returning the saved file's identifier. */
    String saveNotes(UUID userId, UUID notesId, String title, String content);
}
