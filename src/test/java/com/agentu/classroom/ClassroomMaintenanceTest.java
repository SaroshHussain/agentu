package com.agentu.classroom;

import java.io.InputStream;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.agentu.AgentUApplication;
import com.agentu.assignment.AssignmentQuery;
import com.agentu.auth.SettingsQuery;
import com.agentu.common.event.DeadlineSoonEvent;
import com.agentu.common.persistence.Assignment;
import com.agentu.common.persistence.AssignmentStatus;
import com.agentu.common.persistence.Course;
import com.agentu.common.persistence.UserAccount;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.PayloadApplicationEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import static org.assertj.core.api.Assertions.assertThat;

class ClassroomMaintenanceTest {

    private static final Instant NOW = Instant.parse("2026-12-12T12:00:00Z");

    @TempDir
    Path database;

    @Test
    void respectsIndependentPreferencesAndRemembersRemindersAfterRestart() throws Exception {
        UUID reader;
        UUID boundary;
        UUID synced;
        try (var context = start()) {
            synced = student(context, "synced");
            var silent = student(context, "silent");
            var failed = student(context, "failed");
            reader = student(context, "reader");

            boundary = assignment(context, reader, "exact 24h", NOW.plus(1, ChronoUnit.DAYS), AssignmentStatus.PENDING);
            assignment(context, reader, "outside window", NOW.plus(1, ChronoUnit.DAYS).plusSeconds(1),
                    AssignmentStatus.PENDING);
            assignment(context, reader, "submitted", NOW.plusSeconds(1), AssignmentStatus.SUBMITTED);
            assignment(context, reader, "overdue", NOW.minusSeconds(1), AssignmentStatus.PENDING);
            assignment(context, reader, "due now", NOW, AssignmentStatus.PENDING);
            assignment(context, silent, "reminders off", NOW.plusSeconds(60), AssignmentStatus.PENDING);

            var source = context.getBean(TestClassroom.class);
            source.failure = failed;
            source.preferences.put(synced, new SettingsQuery.Settings(true, false));
            source.preferences.put(failed, new SettingsQuery.Settings(true, true));
            source.preferences.put(reader, new SettingsQuery.Settings(false, true));
            UUID failedAssignment = assignment(context, failed, "still remind after sync fails", NOW.plusSeconds(60),
                    AssignmentStatus.PENDING);

            var events = listen(context);
            var maintenance = context.getBean(ClassroomMaintenance.class);
            maintenance.run();
            maintenance.run();

            assertThat(source.fetched).containsExactlyInAnyOrder(synced, failed, failed);
            context.getBean(ClassroomSyncService.class).sync(synced);
            assertThat(source.fetched).containsExactlyInAnyOrder(synced, synced, failed, failed);
            assertThat(events).containsExactlyInAnyOrder(
                    new DeadlineSoonEvent(reader, boundary), new DeadlineSoonEvent(failed, failedAssignment));
            var assignments = context.getBean(AssignmentQuery.class);
            assertThat(assignments.list(synced)).extracting(AssignmentQuery.Details::title)
                    .containsExactly("Sync assignment");
            assertThat(assignments.list(silent)).extracting(AssignmentQuery.Details::title)
                    .containsExactly("reminders off");
            assertThat(assignments.findById(synced, boundary)).isEmpty();
        }

        try (var restarted = start()) {
            var source = restarted.getBean(TestClassroom.class);
            source.preferences.put(reader, new SettingsQuery.Settings(false, true));
            source.preferences.put(synced, new SettingsQuery.Settings(true, false));
            var events = listen(restarted);
            assertThat(restarted.getBean(AssignmentQuery.class).findById(reader, boundary)).isPresent();
            restarted.getBean(ClassroomMaintenance.class).run();
            assertThat(source.fetched).isEmpty();
            assertThat(events).isEmpty();
        }
    }

    @Test
    void overlappingRunDoesNotStartAnotherSyncBatch() throws Exception {
        try (var context = start(); var workers = Executors.newFixedThreadPool(2)) {
            UUID id = student(context, "overlap");
            var source = context.getBean(TestClassroom.class);
            source.preferences.put(id, new SettingsQuery.Settings(true, false));
            source.blocked = id;
            var maintenance = context.getBean(ClassroomMaintenance.class);
            var first = workers.submit(maintenance::run);
            try {
                assertThat(source.started.await(10, TimeUnit.SECONDS)).isTrue();
                workers.submit(maintenance::run).get(3, TimeUnit.SECONDS);
                assertThat(source.fetched).containsExactly(id);
            } finally {
                source.resume.countDown();
            }
            first.get(10, TimeUnit.SECONDS);
        }
    }

    private ConfigurableApplicationContext start() {
        return new SpringApplicationBuilder(AgentUApplication.class, TestBeans.class)
                .web(WebApplicationType.NONE)
                .run("--spring.datasource.url=jdbc:h2:file:" + database.resolve("scheduler").toAbsolutePath(),
                        "--spring.jpa.hibernate.ddl-auto=update");
    }

    private UUID student(ConfigurableApplicationContext context, String name) {
        return context.getBean(EntityManagerFactory.class).callInTransaction(database -> {
            var user = new UserAccount(name + "@example.test", name);
            database.persist(user);
            return user.getId();
        });
    }

    private UUID assignment(ConfigurableApplicationContext context, UUID owner, String title,
                            Instant dueAt, AssignmentStatus status) {
        return context.getBean(EntityManagerFactory.class).callInTransaction(database -> {
            var course = new Course(database.getReference(UserAccount.class, owner), title, title);
            var assignment = new Assignment(course, title, title, "Read the lecture", null, dueAt, status);
            database.persist(course);
            database.persist(assignment);
            return assignment.getId();
        });
    }

    private List<DeadlineSoonEvent> listen(ConfigurableApplicationContext context) {
        var events = new CopyOnWriteArrayList<DeadlineSoonEvent>();
        context.addApplicationListener(event -> {
            if (event instanceof PayloadApplicationEvent<?> payload
                    && payload.getPayload() instanceof DeadlineSoonEvent reminder) {
                events.add(reminder);
            }
        });
        return events;
    }

    static class TestBeans {

        @Bean
        @Primary
        Clock maintenanceClock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }

        @Bean
        @Primary
        TestClassroom testClassroom() {
            return new TestClassroom();
        }

        @Bean
        @Primary
        SettingsQuery testSettings(TestClassroom source) {
            return user -> source.preferences.getOrDefault(user, new SettingsQuery.Settings(false, false));
        }
    }

    static class TestClassroom implements ClassroomAdapter {

        final Map<UUID, SettingsQuery.Settings> preferences = new ConcurrentHashMap<>();
        final List<UUID> fetched = new CopyOnWriteArrayList<>();
        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch resume = new CountDownLatch(1);
        volatile UUID failure;
        volatile UUID blocked;

        @Override
        public Snapshot fetch(UUID userId) {
            fetched.add(userId);
            if (userId.equals(failure)) {
                throw new IllegalStateException("Simulated Classroom outage");
            }
            if (userId.equals(blocked)) {
                started.countDown();
                try {
                    if (!resume.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("The test did not release Classroom");
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Classroom interrupted", exception);
                }
            }
            return new Snapshot(List.of(new Course("synced", "Sync course")),
                    List.of(new Assignment("synced", "synced", "Sync assignment", "Read the lecture",
                            null, NOW.plusSeconds(60), AssignmentStatus.PENDING)), List.of());
        }

        @Override
        public InputStream openMaterial(UUID userId, String externalMaterialId) {
            return InputStream.nullInputStream();
        }
    }
}
