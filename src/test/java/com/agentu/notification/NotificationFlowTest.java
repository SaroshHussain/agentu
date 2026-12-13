package com.agentu.notification;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.agentu.common.persistence.Assignment;
import com.agentu.common.persistence.AssignmentStatus;
import com.agentu.common.persistence.Course;
import com.agentu.common.persistence.UserAccount;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Z3 contract tests for the notification inbox and the settings switches.
 *
 * <p>The acceptance line from the team plan is "a reminder shows in the bell list". That is tested
 * end to end here: the student enables reminders, an assignment enters the twenty-four hour window,
 * the real S3 scheduler records it, and the reminder is returned by {@code GET /api/notifications}.</p>
 */
class NotificationFlowTest extends NotificationApiTestSupport {

    @Test
    void notificationsRequireABearer() {
        ApiClient.Reply reply = notifications(null);

        assertThat(reply.status()).isEqualTo(401);
        assertThat(reply.text("$.code")).isEqualTo("INVALID_SESSION");
        assertThat(reply.header("X-Request-Id")).isNotBlank();
    }

    @Test
    void jobSyncCreatesOneNotificationPerImportedJob() {
        String token = token();
        assertThat(api.post("/api/jobs/sync", "", token).status()).isEqualTo(204);

        List<Map<String, Object>> inbox = notifications(token).list("$");

        assertThat(inbox).hasSize(3);
        assertThat(inbox).extracting(item -> item.get("type")).containsOnly("NEW_JOB");
        assertThat(inbox).extracting(item -> item.get("message").toString())
                .allSatisfy(message -> assertThat(message).startsWith("New job: "));
        assertThat(inbox).extracting(item -> item.get("message").toString())
                .anySatisfy(message -> assertThat(message).contains("Northstar Systems"));
        assertThat(inbox).extracting(item -> item.get("read")).containsOnly(false);

        List<String> jobIds = api.get("/api/jobs", token).list("$").stream()
                .map(job -> job.get("id").toString())
                .toList();
        assertThat(inbox).extracting(item -> item.get("subjectId"))
                .containsExactlyInAnyOrderElementsOf(jobIds);

        List<Instant> created = inbox.stream()
                .map(item -> Instant.parse(item.get("createdAt").toString()))
                .toList();
        assertThat(created).isSortedAccordingTo((left, right) -> right.compareTo(left));
    }

    @Test
    void repeatSyncDoesNotDuplicateNotifications() {
        String token = token();
        api.post("/api/jobs/sync", "", token);
        api.post("/api/jobs/sync", "", token);

        assertThat(notifications(token).list("$")).hasSize(3);
    }

    @Test
    void inboxIsScopedToTheSignedInStudent() {
        String owner = token();
        String stranger = token();
        api.post("/api/jobs/sync", "", owner);

        assertThat(notifications(owner).list("$")).hasSize(3);
        assertThat(notifications(stranger).list("$")).isEmpty();
    }

    @Test
    void notificationCanBeMarkedReadOnce() {
        String token = token();
        api.post("/api/jobs/sync", "", token);
        String id = notifications(token).list("$").getFirst().get("id").toString();

        ApiClient.Reply first = markRead(token, id);
        ApiClient.Reply second = markRead(token, id);

        assertThat(first.status()).isEqualTo(200);
        assertThat(first.text("$.id")).isEqualTo(id);
        assertThat(first.text("$.read")).isEqualTo("true");
        assertThat(second.status()).isEqualTo(200);
        assertThat(second.text("$.read")).isEqualTo("true");
        assertThat(notifications(token).list("$")).extracting(item -> item.get("read"))
                .containsExactlyInAnyOrder(true, false, false);
    }

    @Test
    void anotherStudentCannotMarkOrSeeTheNotification() {
        String owner = token();
        String stranger = token();
        api.post("/api/jobs/sync", "", owner);
        String id = notifications(owner).list("$").getFirst().get("id").toString();

        ApiClient.Reply foreign = markRead(stranger, id);
        ApiClient.Reply unknown = markRead(stranger, UUID.randomUUID().toString());

        assertThat(foreign.status()).isEqualTo(404);
        assertThat(foreign.text("$.code")).isEqualTo("NOTIFICATION_NOT_FOUND");
        assertThat(unknown.status()).isEqualTo(404);
        assertThat(unknown.text("$.code")).isEqualTo("NOTIFICATION_NOT_FOUND");
        assertThat(notifications(owner).list("$")).extracting(item -> item.get("read")).containsOnly(false);
    }

    @Test
    void settingsDefaultToOptOut() {
        String token = token();

        ApiClient.Reply reply = settings(token);

        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.text("$.autoSyncEnabled")).isEqualTo("false");
        assertThat(reply.text("$.deadlineRemindersEnabled")).isEqualTo("false");
    }

    @Test
    void settingsCanBeUpdatedAndReadBack() {
        String token = token();

        ApiClient.Reply updated = updateSettings(token, true, true);

        assertThat(updated.status()).isEqualTo(200);
        assertThat(updated.text("$.autoSyncEnabled")).isEqualTo("true");
        assertThat(updated.text("$.deadlineRemindersEnabled")).isEqualTo("true");
        assertThat(settings(token).text("$.autoSyncEnabled")).isEqualTo("true");
        assertThat(updateSettings(token, false, false).text("$.deadlineRemindersEnabled")).isEqualTo("false");
        assertThat(settings(token).text("$.deadlineRemindersEnabled")).isEqualTo("false");
    }

    @Test
    void settingsRejectIncompleteBodies() {
        String token = token();

        ApiClient.Reply empty = api.put("/api/settings", "{}", token);
        ApiClient.Reply half = api.put("/api/settings", "{\"autoSyncEnabled\":true}", token);
        ApiClient.Reply invalid = api.put("/api/settings", "not json", token);

        assertThat(empty.status()).isEqualTo(400);
        assertThat(empty.text("$.code")).isEqualTo("VALIDATION_FAILED");
        assertThat(half.status()).isEqualTo(400);
        assertThat(half.text("$.code")).isEqualTo("VALIDATION_FAILED");
        assertThat(invalid.status()).isEqualTo(400);
        assertThat(invalid.text("$.code")).isEqualTo("VALIDATION_FAILED");
    }

    @Test
    void settingsRequireABearer() {
        assertThat(settings(null).status()).isEqualTo(401);
        assertThat(updateSettings(null, true, true).status()).isEqualTo(401);
        assertThat(settings(null).text("$.code")).isEqualTo("INVALID_SESSION");
    }

    @Test
    void settingsAreScopedToTheSignedInStudent() {
        String owner = token();
        String stranger = token();
        updateSettings(owner, true, true);

        assertThat(settings(owner).text("$.autoSyncEnabled")).isEqualTo("true");
        assertThat(settings(stranger).text("$.autoSyncEnabled")).isEqualTo("false");
    }

    @Test
    void deadlineReminderAppearsInTheInbox() {
        String token = token();
        UUID student = UUID.fromString(userId(token));
        updateSettings(token, false, true);

        UUID assignmentId = createDueSoonAssignment(student);

        Map<String, Object> reminder = awaitNotification(token, "DEADLINE_SOON", assignmentId.toString());

        assertThat(reminder.get("message").toString())
                .startsWith("Deadline soon: Bell List Lab")
                .contains("Due ");
        assertThat(reminder.get("subjectId")).isEqualTo(assignmentId.toString());
        assertThat(reminder.get("read")).isEqualTo(false);
        assertThat(reminder.get("id")).isNotNull();
        assertThat(reminder.get("createdAt")).isNotNull();
    }

    private static UUID createDueSoonAssignment(UUID studentId) {
        EntityManagerFactory database = context.getBean(EntityManagerFactory.class);

        return database.callInTransaction(entityManager -> {
            UserAccount student = entityManager.find(UserAccount.class, studentId);
            Course course = new Course(student, "notification-course", "Notification Systems");
            entityManager.persist(course);
            Assignment assignment = new Assignment(
                    course,
                    "bell-list-lab",
                    "Bell List Lab",
                    "Prove that the reminder reaches the bell list.",
                    null,
                    Instant.now().plus(Duration.ofHours(2)),
                    AssignmentStatus.PENDING);
            entityManager.persist(assignment);
            return assignment.getId();
        });
    }

    private static Map<String, Object> awaitNotification(String token, String type, String subjectId) {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(20));
        while (Instant.now().isBefore(deadline)) {
            for (Map<String, Object> item : notifications(token).list("$")) {
                if (type.equals(item.get("type")) && subjectId.equals(item.get("subjectId"))) {
                    return item;
                }
            }
            try {
                Thread.sleep(250);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new AssertionError("The reminder wait was interrupted", exception);
            }
        }
        throw new AssertionError("No " + type + " notification for " + subjectId
                + " within 20 seconds; inbox was " + notifications(token).body());
    }
}
