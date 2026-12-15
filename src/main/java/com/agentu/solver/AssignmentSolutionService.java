package com.agentu.solver;

import java.util.UUID;

import com.agentu.ai.AIService;
import com.agentu.auth.ApiException;
import com.agentu.common.persistence.AiTask;
import com.agentu.common.persistence.Assignment;
import com.agentu.common.persistence.TaskStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class AssignmentSolutionService {

    private final AIService ai;
    private final EntityManager database;

    AssignmentSolutionService(AIService ai, EntityManager database) {
        this.ai = ai;
        this.database = database;
    }

    @Transactional
    public Status start(UUID owner, UUID id) {
        ownedAssignment(owner, id, LockModeType.PESSIMISTIC_WRITE);
        AssignmentSolution solution = database.find(AssignmentSolution.class, id);
        AiTask existing = task(solution);
        if (existing != null && existing.getStatus() != TaskStatus.FAILED) {
            return progress(existing);
        }
        UUID taskId = ai.submitAssignmentSolution(owner, id);
        if (solution == null) {
            database.persist(new AssignmentSolution(id, taskId));
        } else {
            solution.retry(taskId);
        }
        return new Status(TaskStatus.QUEUED);
    }

    @Transactional(readOnly = true)
    public Status status(UUID owner, UUID id) {
        ownedAssignment(owner, id, LockModeType.NONE);
        return progress(requiredTask(id));
    }

    @Transactional(readOnly = true)
    public DocumentContent document(UUID owner, UUID id) {
        Assignment assignment = ownedAssignment(owner, id, LockModeType.NONE);
        AiTask task = requiredTask(id);
        if (task.getStatus() != TaskStatus.DONE) {
            throw new SolutionException(HttpStatus.CONFLICT, "SOLUTION_NOT_READY", "The solution is still being generated.");
        }
        var course = assignment.getCourse();
        var student = course.getUser();
        return new DocumentContent(assignment.getTitle(), task.getResult(), course.getTitle(),
                student.getDisplayName(), student.getEmail(), task.getCreatedAt());
    }

    private Assignment ownedAssignment(UUID owner, UUID id, LockModeType lock) {
        Assignment assignment = database.createQuery("""
                select a from Assignment a where a.id = :id and a.course.user.id = :owner
                """, Assignment.class).setParameter("id", id).setParameter("owner", owner)
                .setLockMode(lock).getSingleResultOrNull();
        if (assignment == null) {
            throw new SolutionException(HttpStatus.NOT_FOUND, "ASSIGNMENT_NOT_FOUND", "The assignment was not found.");
        }
        return assignment;
    }

    private AiTask requiredTask(UUID assignmentId) {
        AiTask task = task(database.find(AssignmentSolution.class, assignmentId));
        if (task == null) {
            throw new SolutionException(HttpStatus.NOT_FOUND, "SOLUTION_NOT_FOUND", "No solution has been generated.");
        }
        return task;
    }

    private AiTask task(AssignmentSolution solution) {
        return solution == null ? null : database.find(AiTask.class, solution.taskId());
    }

    private Status progress(AiTask task) {
        return new Status(task.getStatus());
    }

    record Status(TaskStatus status) {
    }

    record DocumentContent(String title, String solution, String course, String student, String email,
                           java.time.Instant date) {
    }

    private static final class SolutionException extends ApiException {
        SolutionException(HttpStatus status, String code, String message) {
            super(status, code, message);
        }
    }
}
