package com.agentu.notes;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface NotesQuery {

    List<Details> list(UUID userId);

    Optional<Details> findById(UUID userId, UUID notesId);

    record Details(UUID id, UUID courseId, UUID materialId, String title, String content, Instant createdAt) {
    }
}
