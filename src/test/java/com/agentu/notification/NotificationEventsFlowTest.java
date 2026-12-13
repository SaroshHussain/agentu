package com.agentu.notification;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.agentu.common.event.DeadlineSoonEvent;
import com.agentu.common.event.DraftReadyEvent;
import com.agentu.common.event.NotesReadyEvent;
import com.agentu.common.event.QuizReadyEvent;
import com.agentu.common.persistence.Assignment;
import com.agentu.common.persistence.AssignmentStatus;
import com.agentu.common.persistence.Course;
import com.agentu.common.persistence.CourseMaterial;
import com.agentu.common.persistence.LectureNotes;
import com.agentu.common.persistence.Quiz;
import com.agentu.common.persistence.SolutionDraft;
import com.agentu.common.persistence.UserAccount;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests the five events Zain owns in the team-plan event table: notes, quiz, draft, deadline and
 * job. Job notifications are covered through a real Gmail sync in {@link NotificationFlowTest};
 * this class publishes the remaining events against persisted rows so the message text,
 * deduplication and per-student scoping are exercised without the AI worker.
 */
class NotificationEventsFlowTest extends NotificationApiTestSupport {

    @Test
    void notesQuizDraftAndDeadlineEventsBecomeInboxMessages() {
        String token = token();
        UUID student = UUID.fromString(userId(token));
        Fixture fixture = createFixture(student);

        context.publishEvent(new NotesReadyEvent(student, fixture.notesId()));
        context.publishEvent(new QuizReadyEvent(student, fixture.quizId()));
        context.publishEvent(new DraftReadyEvent(student, fixture.draftId()));
        context.publishEvent(new DeadlineSoonEvent(student, fixture.assignmentId()));

        List<Map<String, Object>> inbox = notifications(token).list("$");

        assertThat(inbox).hasSize(4);
        assertThat(inbox).extracting(item -> item.get("type"))
                .containsExactlyInAnyOrder("NOTES_READY", "QUIZ_READY", "DRAFT_READY", "DEADLINE_SOON");
        assertThat(messageFor(inbox, "NOTES_READY")).isEqualTo("Notes ready: Design Patterns");
        assertThat(messageFor(inbox, "QUIZ_READY")).isEqualTo("Quiz ready: Design Patterns Quiz");
        assertThat(messageFor(inbox, "DRAFT_READY"))
                .isEqualTo("Draft ready: Bell List Lab. Review it before you submit.");
        assertThat(messageFor(inbox, "DEADLINE_SOON"))
                .startsWith("Deadline soon: Bell List Lab. Due ");
        assertThat(inbox).extracting(item -> item.get("read")).containsOnly(false);
    }

    @Test
    void repeatEventDoesNotDuplicateTheMessage() {
        String token = token();
        UUID student = UUID.fromString(userId(token));
        Fixture fixture = createFixture(student);

        context.publishEvent(new NotesReadyEvent(student, fixture.notesId()));
        context.publishEvent(new NotesReadyEvent(student, fixture.notesId()));

        assertThat(notifications(token).list("$")).hasSize(1);
    }

    @Test
    void eventsForMissingOrForeignRowsCreateNoMessage() {
        String owner = token();
        String stranger = token();
        UUID ownerId = UUID.fromString(userId(owner));
        UUID strangerId = UUID.fromString(userId(stranger));
        Fixture fixture = createFixture(ownerId);

        context.publishEvent(new NotesReadyEvent(ownerId, UUID.randomUUID()));
        context.publishEvent(new NotesReadyEvent(strangerId, fixture.notesId()));
        context.publishEvent(new DeadlineSoonEvent(strangerId, fixture.assignmentId()));

        assertThat(notifications(owner).list("$")).isEmpty();
        assertThat(notifications(stranger).list("$")).isEmpty();
    }

    @Test
    void notificationEndpointsRequireABearer() {
        assertThat(api.get("/api/notifications", null).status()).isEqualTo(401);
        assertThat(api.post("/api/notifications/" + UUID.randomUUID() + "/read", "", null).status())
                .isEqualTo(401);
        assertThat(api.get("/api/settings", null).status()).isEqualTo(401);
        assertThat(api.put("/api/settings", "{\"autoSyncEnabled\":true,\"deadlineRemindersEnabled\":true}", null)
                .status()).isEqualTo(401);
    }

    @Test
    void longTitlesStillFitTheMessageColumn() {
        String token = token();
        UUID student = UUID.fromString(userId(token));
        String longTitle = "T".repeat(255);
        UUID[] ids = createLongTitledRows(student, longTitle);

        context.publishEvent(new NotesReadyEvent(student, ids[0]));
        context.publishEvent(new DeadlineSoonEvent(student, ids[1]));

        List<Map<String, Object>> inbox = notifications(token).list("$");

        assertThat(inbox).hasSize(2);
        assertThat(inbox).extracting(item -> item.get("message").toString())
                .allSatisfy(message -> assertThat(message.length()).isBetween(256, 999));
    }

    private static UUID[] createLongTitledRows(UUID studentId, String title) {
        EntityManagerFactory database = context.getBean(EntityManagerFactory.class);

        return database.callInTransaction(entityManager -> {
            UserAccount student = entityManager.find(UserAccount.class, studentId);
            Course course = new Course(student, "long-title-course", "Long Titles");
            entityManager.persist(course);

            CourseMaterial material = new CourseMaterial(
                    course, "long-title-material", title, "long.pdf", "application/pdf");
            entityManager.persist(material);

            LectureNotes notes = new LectureNotes(material, "Long title notes.", Instant.now());
            entityManager.persist(notes);

            Assignment assignment = new Assignment(
                    course,
                    "long-title-assignment",
                    title,
                    "Check the message column.",
                    null,
                    Instant.now().plus(Duration.ofHours(2)),
                    AssignmentStatus.PENDING);
            entityManager.persist(assignment);

            return new UUID[]{notes.getId(), assignment.getId()};
        });
    }

    private static String messageFor(List<Map<String, Object>> inbox, String type) {
        return inbox.stream()
                .filter(item -> type.equals(item.get("type")))
                .map(item -> item.get("message").toString())
                .findFirst()
                .orElseThrow(() -> new AssertionError("No " + type + " message in " + inbox));
    }

    private static Fixture createFixture(UUID studentId) {
        EntityManagerFactory database = context.getBean(EntityManagerFactory.class);

        return database.callInTransaction(entityManager -> {
            UserAccount student = entityManager.find(UserAccount.class, studentId);
            Course course = new Course(student, "design-course", "Software Design");
            entityManager.persist(course);

            CourseMaterial material = new CourseMaterial(
                    course, "design-slides", "Design Patterns", "design-patterns.pdf", "application/pdf");
            entityManager.persist(material);

            LectureNotes notes = new LectureNotes(material, "Cohesion and coupling notes.", Instant.now());
            entityManager.persist(notes);

            Quiz quiz = new Quiz(notes, "Design Patterns Quiz", Instant.now());
            entityManager.persist(quiz);

            Assignment assignment = new Assignment(
                    course,
                    "bell-list-lab",
                    "Bell List Lab",
                    "Prove that the reminder reaches the bell list.",
                    null,
                    Instant.now().plus(Duration.ofHours(2)),
                    AssignmentStatus.PENDING);
            entityManager.persist(assignment);

            SolutionDraft draft = new SolutionDraft(assignment, "An Observer example.", Instant.now());
            entityManager.persist(draft);

            return new Fixture(notes.getId(), quiz.getId(), assignment.getId(), draft.getId());
        });
    }

    private record Fixture(UUID notesId, UUID quizId, UUID assignmentId, UUID draftId) {
    }
}
