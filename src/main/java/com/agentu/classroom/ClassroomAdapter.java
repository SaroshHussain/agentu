package com.agentu.classroom;

import java.io.InputStream;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.agentu.assignment.AssignmentAttachment;
import com.agentu.common.persistence.AssignmentStatus;

/** Port for Classroom snapshots and material downloads. */
public interface ClassroomAdapter {

    Snapshot fetch(UUID userId);

    /** Open material content. The caller closes the returned stream. */
    InputStream openMaterial(UUID userId, String externalMaterialId);

    record Snapshot(List<Course> courses, List<Assignment> assignments, List<Material> materials) {

        public Snapshot {
            courses = List.copyOf(courses);
            assignments = List.copyOf(assignments);
            materials = List.copyOf(materials);
        }
    }

    record Course(String externalId, String title) {
    }

    record Assignment(String externalId, String courseExternalId, String title, String instructions,
                      String attachmentText, Instant dueAt, AssignmentStatus status,
                      List<AssignmentAttachment> attachments, String classroomUrl) {
        public Assignment(String externalId, String courseExternalId, String title, String instructions,
                          String attachmentText, Instant dueAt, AssignmentStatus status) {
            this(externalId, courseExternalId, title, instructions, attachmentText, dueAt, status, List.of(), null);
        }

        public Assignment {
            attachments = attachments == null ? List.of() : List.copyOf(attachments);
        }
    }

    record Material(String externalId, String courseExternalId, String title, String fileName,
                    String contentType, String lectureKey) {
        public Material(String externalId, String courseExternalId, String title, String fileName,
                        String contentType) {
            this(externalId, courseExternalId, title, fileName, contentType, null);
        }
    }
}
