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

@Repository
@Transactional(readOnly = true)
class DatabaseAssignmentQuery implements AssignmentQuery {

    // The M1 sample profile is used outside requests and has no persisted account.
    private static final Details SAMPLE = new Details(
            SampleIds.ASSIGNMENT, SampleIds.COURSE, "Design Patterns Exercise",
            "Explain the Observer pattern.", "Include a class diagram.",
            Instant.parse("2030-01-12T12:00:00Z"), AssignmentStatus.PENDING);

    private final EntityManager database;

    DatabaseAssignmentQuery(EntityManager database) {
        this.database = database;
    }

    @Override
    public List<Details> list(UUID userId) {
        if (SampleIds.USER.equals(userId)) {
            return List.of(SAMPLE);
        }
        return database.createQuery("""
                select a from Assignment a join fetch a.course c
                where c.user.id = :user order by a.dueAt asc nulls last, a.title, a.id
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
        var assignment = database.createQuery("""
                select a from Assignment a join fetch a.course c
                where c.user.id = :user and a.id = :id
                """, Assignment.class)
                .setParameter("user", userId)
                .setParameter("id", assignmentId)
                .getSingleResultOrNull();
        return Optional.ofNullable(assignment).map(DatabaseAssignmentQuery::details);
    }

    private static Details details(Assignment assignment) {
        return new Details(assignment.getId(), assignment.getCourse().getId(), assignment.getTitle(),
                assignment.getInstructions(), assignment.getAttachmentText(), assignment.getDueAt(),
                assignment.getStatus());
    }
}
