package com.agentu.notes;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import com.agentu.AgentUApplication;
import com.agentu.common.persistence.Course;
import com.agentu.common.persistence.CourseMaterial;
import com.agentu.common.persistence.LectureNotes;
import com.agentu.common.persistence.UserAccount;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NotesLibraryTest {

    @Test
    void isolatesNotesAndRetriesOnlyFailedDriveSaves() {
        try (var context = new SpringApplicationBuilder(AgentUApplication.class, TestBeans.class)
                .web(org.springframework.boot.WebApplicationType.NONE)
                .run("--spring.datasource.url=jdbc:h2:mem:notes-library",
                        "--spring.jpa.hibernate.ddl-auto=create-drop")) {
            var ids = context.getBean(EntityManagerFactory.class).callInTransaction(database -> {
                var owner = new UserAccount("notes@example.test", "Notes Student");
                var course = new Course(owner, "database-systems", "Database Systems");
                var material = new CourseMaterial(course, "joins", "SQL Joins", "joins.pdf", "application/pdf");
                var note = new LectureNotes(material, "An outer join retains unmatched rows.", Instant.EPOCH);
                database.persist(owner);
                database.persist(course);
                database.persist(material);
                database.persist(note);
                return new UUID[]{owner.getId(), note.getId()};
            });

            var query = context.getBean(NotesQuery.class);
            var drive = context.getBean(NotesDriveService.class);
            UUID stranger = UUID.randomUUID();
            assertThat(query.list(ids[0])).hasSize(1);
            assertThat(query.list(stranger)).isEmpty();
            assertThat(query.findById(stranger, ids[1])).isEmpty();
            assertThatThrownBy(() -> drive.save(stranger, ids[1]))
                    .hasMessageContaining("Note was not found");

            assertThat(drive.status(ids[1]).status().name()).isEqualTo("NOT_SAVED");
            assertThat(drive.save(ids[0], ids[1]).status().name()).isEqualTo("FAILED");
            assertThat(drive.status(ids[1]).status().name()).isEqualTo("FAILED");
            var saved = drive.save(ids[0], ids[1]);
            assertThat(saved.status().name()).isEqualTo("SAVED");
            assertThat(saved.fileId()).isEqualTo("mock-drive-" + ids[1]);
            assertThat(drive.save(ids[0], ids[1])).isEqualTo(saved);
            assertThat(context.getBean(AtomicInteger.class).get()).isEqualTo(2);

            // A prior release stored the Drive ID without a PDF marker.
            context.getBean(EntityManagerFactory.class).runInTransaction(database ->
                    database.createQuery("update DriveSave set pdfSaved = null where notesId = :id")
                            .setParameter("id", ids[1]).executeUpdate());
            var legacy = drive.status(ids[1]);
            assertThat(legacy.status()).isEqualTo(NotesDriveService.Status.LEGACY_TEXT);
            assertThat(legacy.fileId()).isEqualTo(saved.fileId());
            assertThat(drive.save(ids[0], ids[1])).isEqualTo(saved);
            assertThat(context.getBean(AtomicInteger.class).get()).isEqualTo(3);
        }
    }

    static class TestBeans {

        @Bean
        AtomicInteger driveAttempts() {
            return new AtomicInteger();
        }

        @Bean
        @Primary
        DriveAdapter retryingDrive(AtomicInteger attempts) {
            return (userId, notesId, title, content) -> {
                if (attempts.incrementAndGet() == 1) {
                    throw new IllegalStateException("Simulated adapter failure");
                }
                return "mock-drive-" + notesId;
            };
        }
    }
}
