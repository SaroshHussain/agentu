package com.agentu.assignment;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.agentu.common.persistence.AssignmentStatus;

public interface AssignmentQuery {

    List<Details> list(UUID userId);

    Optional<Details> findById(UUID userId, UUID assignmentId);

    record Details(UUID id, UUID courseId, String title, String instructions,
                   String attachmentText, Instant dueAt, AssignmentStatus status) {
    }
}
