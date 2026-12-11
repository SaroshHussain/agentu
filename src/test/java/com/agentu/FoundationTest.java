package com.agentu;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import com.agentu.ai.AIService;
import com.agentu.ai.TaskType;
import com.agentu.assignment.AssignmentQuery;
import com.agentu.auth.CurrentUser;
import com.agentu.auth.SettingsQuery;
import com.agentu.classroom.ClassroomAdapter;
import com.agentu.common.event.NotesReadyEvent;
import com.agentu.common.persistence.Course;
import com.agentu.common.persistence.CourseMaterial;
import com.agentu.common.persistence.LectureNotes;
import com.agentu.common.persistence.Quiz;
import com.agentu.common.persistence.QuizQuestion;
import com.agentu.common.persistence.UserAccount;
import com.agentu.job.GmailAdapter;
import com.agentu.job.JobQuery;
import com.agentu.notes.DriveAdapter;
import com.agentu.notes.NotesQuery;
import com.agentu.quiz.QuizQuery;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.PayloadApplicationEvent;

import static org.assertj.core.api.Assertions.assertThat;

class FoundationTest {

    private static ConfigurableApplicationContext context;

    @BeforeAll
    static void startBackend() {
        context = new SpringApplicationBuilder(AgentUApplication.class).run(
                "--server.port=0",
                "--spring.datasource.url=jdbc:h2:mem:foundation",
                "--spring.jpa.hibernate.ddl-auto=create-drop");
    }

    @AfterAll
    static void stopBackend() {
        if (context != null) {
            context.close();
        }
    }

    @Test
    void healthEndpointReportsAnAvailableBackend() throws Exception {
        int port = ((WebServerApplicationContext) context).getWebServer().getPort();
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/health"))
                .timeout(Duration.ofSeconds(5))
                .build();

        try (var client = HttpClient.newHttpClient()) {
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());

            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.body()).isEqualTo("{\"status\":\"UP\"}");
        }
    }

    @Test
    void samplePortsShareAConsistentUserAndSupportFeatureDevelopment() throws Exception {
        var user = context.getBean(CurrentUser.class).current().orElseThrow();
        var settings = context.getBean(SettingsQuery.class).get(user.id());
        var assignments = context.getBean(AssignmentQuery.class);
        var notes = context.getBean(NotesQuery.class).list(user.id()).getFirst();
        var quizzes = context.getBean(QuizQuery.class);
        var jobs = context.getBean(JobQuery.class);
        var classroom = context.getBean(ClassroomAdapter.class);
        var snapshot = classroom.fetch(user.id());
        var ai = context.getBean(AIService.class);

        assertThat(settings.autoSyncEnabled()).isTrue();
        assertThat(assignments.list(user.id()).getFirst().attachmentText()).isNotBlank();
        assertThat(assignments.list(UUID.randomUUID())).isEmpty();
        assertThat(quizzes.list(user.id()).getFirst().notesId()).isEqualTo(notes.id());
        assertThat(jobs.list(user.id())).hasSize(1);
        assertThat(context.getBean(GmailAdapter.class).listMessages(user.id())).hasSize(1);
        assertThat(context.getBean(DriveAdapter.class).saveNotes(user.id(), notes.id(), notes.title(), notes.content()))
                .endsWith(notes.id().toString());
        assertThat(ai.run(TaskType.NOTES, "Sample material")).isNotBlank();
        assertThat(ai.submit(TaskType.NOTES, "Sample material")).isNotNull();
        assertThat(snapshot.courses()).hasSize(1);

        var materialId = snapshot.materials().getFirst().externalId();
        try (var material = classroom.openMaterial(user.id(), materialId)) {
            assertThat(new String(material.readAllBytes(), StandardCharsets.UTF_8)).contains("Cohesion");
        }
    }

    @Test
    void publishesTypedDomainEventsThroughSpring() {
        var received = new AtomicReference<NotesReadyEvent>();
        context.addApplicationListener(event -> {
            if (event instanceof PayloadApplicationEvent<?> payload
                    && payload.getPayload() instanceof NotesReadyEvent notesReady) {
                received.set(notesReady);
            }
        });
        var notesReady = new NotesReadyEvent(UUID.randomUUID(), UUID.randomUUID());

        context.publishEvent(notesReady);

        assertThat(received.get()).isEqualTo(notesReady);
    }

    @Test
    void persistsTheCourseAndQuizGraphWithOrderedOptions() {
        var factory = context.getBean(EntityManagerFactory.class);
        var now = Instant.parse("2026-12-11T09:00:00Z");

        UUID questionId = factory.callInTransaction(entityManager -> {
            var account = new UserAccount("quiz-student@example.test", "Quiz Student");
            var course = new Course(account, "course-1", "Software Design");
            var material = new CourseMaterial(course, "material-1", "Cohesion", "cohesion.pdf", "application/pdf");
            var notes = new LectureNotes(material, "Sample notes.", now);
            var quiz = new Quiz(notes, "Cohesion Quiz", now);
            var question = new QuizQuestion(quiz, 1, "Where are related responsibilities grouped?",
                    List.of("Across unrelated modules", "Within one module"), 1);

            entityManager.persist(account);
            entityManager.persist(course);
            entityManager.persist(material);
            entityManager.persist(notes);
            entityManager.persist(quiz);
            entityManager.persist(question);
            return question.getId();
        });

        factory.runInTransaction(entityManager -> {
            var question = entityManager.find(QuizQuestion.class, questionId);

            assertThat(question.getOptions()).containsExactly("Across unrelated modules", "Within one module");
            assertThat(question.getCorrectOptionIndex()).isEqualTo(1);
            assertThat(question.getQuiz().getNotes().getMaterial().getCourse().getExternalId())
                    .isEqualTo("course-1");
        });
    }
}
