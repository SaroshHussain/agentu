package com.agentu.solver;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.agentu.ai.AIService;
import com.agentu.ai.TaskType;
import com.agentu.auth.ApiException;
import com.agentu.common.event.DraftReadyEvent;
import com.agentu.common.persistence.AiTask;
import com.agentu.common.persistence.Assignment;
import com.agentu.common.persistence.SolutionDraft;
import com.agentu.common.persistence.TaskStatus;
import com.agentu.common.persistence.UserAccount;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class DraftService {

    private final EntityManager database;
    private final AIService ai;
    private final Clock clock;

    DraftService(EntityManager database, AIService ai, Clock clock) {
        this.database = database;
        this.ai = ai;
        this.clock = clock;
    }

    @Transactional
    public Submission start(UUID userId, UUID assignmentId) {
        if (database.find(UserAccount.class, userId, LockModeType.PESSIMISTIC_WRITE) == null) {
            throw missingAssignment();
        }

        var assignment = database.createQuery("""
                select a from Assignment a where a.id = :id and a.course.user.id = :owner
                """, Assignment.class)
                .setParameter("id", assignmentId)
                .setParameter("owner", userId)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getSingleResultOrNull();
        if (assignment == null) {
            throw missingAssignment();
        }

        var draft = findDraft(assignmentId);
        var generation = database.find(DraftGeneration.class, assignmentId);
        if (draft != null) {
            return new Submission(generation == null ? null : generation.taskId(), draft.getId());
        }
        if (generation != null && taskStatus(generation) != TaskStatus.FAILED) {
            return new Submission(generation.taskId(), null);
        }

        String attachment = assignment.getAttachmentText();
        String input = """
                Assignment: %s

                Instructions:
                %s

                Attachment text:
                %s
                """.formatted(assignment.getTitle(), assignment.getInstructions(),
                attachment == null || attachment.isBlank() ? "No attachment text available." : attachment);
        UUID taskId = ai.submit(userId, TaskType.SOLVE, input);
        if (generation == null) {
            database.persist(new DraftGeneration(assignmentId, taskId));
        } else {
            generation.retry(taskId);
        }
        return new Submission(taskId, null);
    }

    @Transactional(readOnly = true)
    public DraftView get(UUID userId, UUID assignmentId) {
        var draft = database.createQuery("""
                select d from SolutionDraft d
                where d.assignment.id = :id and d.assignment.course.user.id = :owner
                """, SolutionDraft.class)
                .setParameter("id", assignmentId)
                .setParameter("owner", userId)
                .getSingleResultOrNull();
        if (draft == null) {
            throw new DraftException(HttpStatus.NOT_FOUND, "DRAFT_NOT_FOUND", "The solution draft was not found.");
        }
        return new DraftView(draft.getId(), assignmentId, draft.getContent(), draft.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public List<UUID> readyAssignments() {
        return database.createQuery("""
                select g.assignmentId from DraftGeneration g
                where exists (select t.id from AiTask t where t.id = g.taskId and t.status = :done)
                and not exists (select d.id from SolutionDraft d where d.assignment.id = g.assignmentId)
                order by g.assignmentId
                """, UUID.class)
                .setParameter("done", TaskStatus.DONE)
                .getResultList();
    }

    @Transactional
    public DraftReadyEvent finish(UUID assignmentId) {
        var assignment = database.find(Assignment.class, assignmentId, LockModeType.PESSIMISTIC_WRITE);
        if (assignment == null || findDraft(assignmentId) != null) {
            return null;
        }
        var generation = database.find(DraftGeneration.class, assignmentId);
        if (generation == null) {
            return null;
        }
        var task = database.find(AiTask.class, generation.taskId());
        if (task == null || task.getStatus() != TaskStatus.DONE) {
            return null;
        }
        var draft = new SolutionDraft(assignment, task.getResult(), clock.instant());
        database.persist(draft);
        return new DraftReadyEvent(assignment.getCourse().getUser().getId(), draft.getId());
    }

    private TaskStatus taskStatus(DraftGeneration generation) {
        var task = database.find(AiTask.class, generation.taskId());
        return task == null ? TaskStatus.FAILED : task.getStatus();
    }

    private SolutionDraft findDraft(UUID assignmentId) {
        return database.createQuery("select d from SolutionDraft d where d.assignment.id = :assignment", SolutionDraft.class)
                .setParameter("assignment", assignmentId)
                .getSingleResultOrNull();
    }

    private static DraftException missingAssignment() {
        return new DraftException(HttpStatus.NOT_FOUND, "ASSIGNMENT_NOT_FOUND", "The assignment was not found.");
    }

    record Submission(UUID taskId, UUID draftId) {
    }

    record DraftView(UUID id, UUID assignmentId, String content, Instant createdAt) {
    }

    static final class DraftException extends ApiException {

        DraftException(HttpStatus status, String code, String message) {
            super(status, code, message);
        }
    }
}
