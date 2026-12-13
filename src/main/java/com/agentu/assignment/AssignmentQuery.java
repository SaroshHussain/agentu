package com.agentu.assignment;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.agentu.common.persistence.AssignmentStatus;

public interface AssignmentQuery {

    List<Details> list(UUID userId);

    Optional<Details> findById(UUID userId, UUID assignmentId);

    default Optional<Source> source(UUID userId, UUID assignmentId) {
        return findById(userId, assignmentId).map(details -> new Source(details, List.of(), null));
    }

    record Source(Details details, List<AssignmentAttachment> attachments, String classroomUrl) {
    }

    record Details(UUID id, UUID courseId, String title, String instructions,
                   String attachmentText, Instant dueAt, AssignmentStatus status) {
    }
}
