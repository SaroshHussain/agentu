package com.agentu.assignment;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.agentu.common.persistence.Assignment;
import com.agentu.common.persistence.AssignmentStatus;
import com.agentu.common.sample.SampleIds;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Repository
@Transactional(readOnly = true)
class DatabaseAssignmentQuery implements AssignmentQuery {

    // The M1 sample profile is used outside requests and has no persisted account.
    private static final Details SAMPLE = new Details(
            SampleIds.ASSIGNMENT, SampleIds.COURSE, "Design Patterns Exercise",
            "Explain the Observer pattern.", "Include a class diagram.",
            Instant.parse("2030-01-12T12:00:00Z"), AssignmentStatus.PENDING);

    private final EntityManager database;
    private final ObjectMapper json;

    DatabaseAssignmentQuery(EntityManager database, ObjectMapper json) {
        this.database = database;
        this.json = json;
    }

    @Override
    public List<Details> list(UUID userId) {
        if (SampleIds.USER.equals(userId)) {
            return List.of(SAMPLE);
        }
        return database.createQuery("""
                select a from Assignment a join fetch a.course c
                where c.user.id = :user and (c.active = true or c.active is null) order by a.dueAt asc nulls last, a.title, a.id
                """, Assignment.class)
                .setParameter("user", userId)
                .getResultList().stream()
                .map(DatabaseAssignmentQuery::details)
                .toList();
    }

    @Override
    public Optional<Details> findById(UUID userId, UUID assignmentId) {
        if (SampleIds.USER.equals(userId)) {
            return Optional.of(SAMPLE).filter(item -> item.id().equals(assignmentId));
        }
        return load(userId, assignmentId).map(DatabaseAssignmentQuery::details);
    }

    @Override
    public Optional<Source> source(UUID userId, UUID assignmentId) {
        return load(userId, assignmentId).map(assignment -> new Source(details(assignment),
                assignment.getAttachmentsJson() == null ? legacyAttachments(assignment)
                        : json.readValue(assignment.getAttachmentsJson(), new TypeReference<List<AssignmentAttachment>>() {}),
                assignment.getClassroomUrl()));
    }

    private List<AssignmentAttachment> legacyAttachments(Assignment assignment) {
        // Snapshots imported before attachment metadata was stored retain a source post key.
        return database.createQuery("""
                select m from CourseMaterial m where m.course.id = :course and m.lectureKey = :post
                order by m.fileName, m.id
                """, com.agentu.common.persistence.CourseMaterial.class)
                .setParameter("course", assignment.getCourse().getId())
                .setParameter("post", "work:" + assignment.getExternalId())
                .getResultList().stream()
                .map(m -> new AssignmentAttachment(m.getFileName(), m.getContentType(),
                        "https://drive.google.com/open?id=" + java.net.URLEncoder.encode(m.getExternalId(),
                                java.nio.charset.StandardCharsets.UTF_8), m.getExternalId()))
                .toList();
    }

    private Optional<Assignment> load(UUID userId, UUID assignmentId) {
        var assignment = database.createQuery("""
                select a from Assignment a join fetch a.course c
                where c.user.id = :user and a.id = :id
                """, Assignment.class)
                .setParameter("user", userId)
                .setParameter("id", assignmentId)
                .getSingleResultOrNull();
        return Optional.ofNullable(assignment);
    }

    private static Details details(Assignment assignment) {
        return new Details(assignment.getId(), assignment.getCourse().getId(), assignment.getTitle(),
                assignment.getInstructions(), assignment.getAttachmentText(), assignment.getDueAt(),
                assignment.getStatus());
    }
}
