package com.agentu.notes;

import java.util.Objects;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!google-oauth")
class MockDriveAdapter implements DriveAdapter {

    @Override
    public String saveNotes(UUID userId, UUID notesId, String title, String content) {
        Objects.requireNonNull(notesId, "notesId");
        return "sample-drive-" + notesId;
    }
}
