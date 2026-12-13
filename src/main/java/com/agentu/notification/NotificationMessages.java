package com.agentu.notification;

import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.agentu.assignment.AssignmentQuery;
import com.agentu.job.JobQuery;
import com.agentu.notes.NotesQuery;
import com.agentu.quiz.QuizQuery;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Builds the bell-list text for the events Zain owns.
 *
 * <p>Every lookup is scoped to the student in the event, so an event carrying another student's
 * subject id produces no message. The methods return an empty {@link Optional} when the referenced
 * row no longer exists; the listener then logs the gap instead of storing a meaningless row.</p>
 *
 * <p>Draft and material titles have no shared query port yet, so they are read directly from the
 * M1 entities with an ownership condition. Swapping either to a port later touches only this
 * class.</p>
 */
@Component
@Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW)
class NotificationMessages {

    private static final DateTimeFormatter DUE_FORMAT =
            DateTimeFormatter.ofPattern("EEE, d MMM yyyy HH:mm 'UTC'", Locale.ENGLISH)
                    .withZone(ZoneOffset.UTC);

    private final JobQuery jobs;
    private final AssignmentQuery assignments;
    private final NotesQuery notes;
    private final QuizQuery quizzes;
    private final EntityManager database;

    NotificationMessages(
            JobQuery jobs,
            AssignmentQuery assignments,
            NotesQuery notes,
            QuizQuery quizzes,
            EntityManager database
    ) {
        this.jobs = jobs;
        this.assignments = assignments;
        this.notes = notes;
        this.quizzes = quizzes;
        this.database = database;
    }

    /** @return the message for a newly imported job, or empty when the student does not own it */
    Optional<String> newJob(UUID userId, UUID jobId) {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(jobId, "jobId");
        return jobs.findById(userId, jobId).map(job -> {
            String message = "New job: " + job.role() + " at " + job.company();
            if (job.location() != null && !job.location().isBlank()) {
                message += " (" + job.location() + ")";
            }
            return message;
        });
    }

    /** @return the message for ready lecture notes, or empty when the notes are not owned */
    Optional<String> notesReady(UUID userId, UUID notesId) {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(notesId, "notesId");
        return notes.findById(userId, notesId).map(note -> "Notes ready: " + note.title());
    }

    /** @return the message for a generated quiz, or empty when the quiz is not owned */
    Optional<String> quizReady(UUID userId, UUID quizId) {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(quizId, "quizId");
        return quizzes.findById(userId, quizId).map(quiz -> "Quiz ready: " + quiz.title());
    }

    /** @return the message for a saved draft, or empty when the draft is not owned */
    Optional<String> draftReady(UUID userId, UUID draftId) {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(draftId, "draftId");
        return database.createQuery("""
                        select d.assignment.title from SolutionDraft d
                        where d.id = :draft and d.assignment.course.user.id = :student
                        """, String.class)
                .setParameter("draft", draftId)
                .setParameter("student", userId)
                .getResultStream()
                .findFirst()
                .map(title -> "Draft ready: " + title + ". Review it before you submit.");
    }

    /** @return the reminder for an assignment inside the twenty-four hour window */
    Optional<String> deadlineSoon(UUID userId, UUID assignmentId) {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(assignmentId, "assignmentId");
        return assignments.findById(userId, assignmentId).map(assignment -> {
            String message = "Deadline soon: " + assignment.title() + ".";
            if (assignment.dueAt() != null) {
                message += " Due " + DUE_FORMAT.format(assignment.dueAt()) + ".";
            }
            return message;
        });
    }
}
