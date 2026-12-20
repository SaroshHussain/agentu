package com.agentu.notes;

import com.agentu.auth.ApiException;
import com.agentu.classroom.ClassroomCourseFilter;
import com.agentu.common.persistence.ConnectionService;
import com.agentu.common.persistence.Course;
import com.agentu.common.persistence.CourseMaterial;
import com.agentu.common.persistence.UserAccount;
import com.agentu.google.GoogleWorkspaceAccess;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AutomaticNotes {
    private final EntityManager database;
    private final NotesGenerationService generation;
    private final NotesDriveService drive;
    private final LectureTextExtractor extractor;
    private final GoogleWorkspaceAccess google;
    private final Clock clock;

    AutomaticNotes(EntityManager database, NotesGenerationService generation, NotesDriveService drive,
            LectureTextExtractor extractor, ObjectProvider<GoogleWorkspaceAccess> google, Clock clock) {
        this.database = database;
        this.generation = generation;
        this.drive = drive;
        this.extractor = extractor;
        this.google = google.getIfAvailable();
        this.clock = clock;
    }

    @Transactional
    public void enqueue(CourseMaterial material) {
        String source = material.getLectureKey();
        boolean courseworkAttachment = source != null && source.startsWith("work:");
        if (!courseworkAttachment && extractor.supports(material.getContentType())
                && enabled(material.getCourse().getId())) {
            database.persist(new AutomaticNotesRun(material, clock.instant()));
        }
    }

    @Transactional(readOnly = true)
    public boolean hasEnabledCourse(UUID userId) {
        return database
            .createQuery("""
                    select r from AutomaticNotesRule r, Course c
                    where r.courseId = c.id and c.user.id = :user and r.enabled = true
                        and (c.active = true or c.active is null)
                    """, AutomaticNotesRule.class)
            .setParameter("user", userId)
            .getResultList()
            .stream()
            .findAny()
            .isPresent();
    }

    @Transactional(readOnly = true)
    public CourseState state(UUID userId, UUID courseId) {
        requireCourse(userId, courseId);
        return stateForCourse(userId, courseId);
    }

    @Transactional(readOnly = true)
    public List<RunView> recent(UUID userId) {
        boolean connected = connected(userId);
        return database
            .createQuery("""
                    select r from AutomaticNotesRun r join fetch r.material m join fetch m.course c
                    where c.user.id = :user and (c.active = true or c.active is null)
                    order by r.queuedAt desc, r.materialId
                    """, AutomaticNotesRun.class)
            .setParameter("user", userId)
            .setMaxResults(5)
            .getResultList()
            .stream()
            .filter(run -> !ClassroomCourseFilter.excludes(run.material.getCourse().getTitle()))
            .map(run -> view(userId, run, connected))
            .toList();
    }

    @Transactional
    public CourseState setEnabled(UUID userId, UUID courseId, boolean enabled) {
        database.find(UserAccount.class, userId, LockModeType.PESSIMISTIC_WRITE);
        requireCourse(userId, courseId);
        AutomaticNotesRule rule = database.find(AutomaticNotesRule.class, courseId);
        if (rule == null) {
            rule = new AutomaticNotesRule(courseId);
            database.persist(rule);
        }

        rule.enabled = enabled;
        if (!enabled) {
            database
                .createQuery("""
                        update AutomaticNotesRun r set r.state = :skipped
                        where r.materialId in (select m.id from CourseMaterial m where m.course.id = :course)
                            and r.state = :queued
                        """)
                .setParameter("course", courseId)
                .setParameter("queued", AutomaticNotesRun.State.QUEUED)
                .setParameter("skipped", AutomaticNotesRun.State.SKIPPED)
                .executeUpdate();
        }

        return stateForCourse(userId, courseId);
    }

    @Transactional(readOnly = true)
    public List<UUID> queued() {
        return database
            .createQuery("""
                    select r.materialId from AutomaticNotesRun r where r.state = :queued
                    order by r.queuedAt, r.materialId
                    """, UUID.class)
            .setParameter("queued", AutomaticNotesRun.State.QUEUED)
            .getResultList();
    }

    @Transactional
    public boolean start(UUID materialId) {
        UUID userId = database
            .createQuery("""
                    select r.material.course.user.id from AutomaticNotesRun r where r.materialId = :material
                    """, UUID.class)
            .setParameter("material", materialId)
            .getSingleResultOrNull();
        if (userId == null || database.find(UserAccount.class, userId, LockModeType.PESSIMISTIC_WRITE) == null) {
            return false;
        }

        if (!connected(userId)) {
            return false;
        }

        AutomaticNotesRun run = database.find(AutomaticNotesRun.class, materialId, LockModeType.PESSIMISTIC_WRITE);
        if (run == null || run.state != AutomaticNotesRun.State.QUEUED) {
            return false;
        }
        Course course = run.material.getCourse();
        if (!course.isActive() || ClassroomCourseFilter.excludes(course.getTitle()) || !enabled(course.getId())) {
            run.state = AutomaticNotesRun.State.SKIPPED;
            return false;
        }
        NotesGenerationService.Submission submission = generation.start(userId, materialId);
        run.noteId = submission.noteId();
        run.state = AutomaticNotesRun.State.STARTED;
        return true;
    }

    @Transactional(readOnly = true)
    public List<DriveWork> unsavedNotes() {
        return database
            .createQuery("""
                    select r.material.course.user.id, coalesce(r.noteId, g.noteId)
                    from AutomaticNotesRun r left join NotesGeneration g on g.materialId = r.materialId
                    where r.state = :started and coalesce(r.noteId, g.noteId) is not null
                        and not exists (select s.notesId from DriveSave s where s.notesId = coalesce(r.noteId, g.noteId))
                    """, Object[].class)
            .setParameter("started", AutomaticNotesRun.State.STARTED)
            .getResultList()
            .stream()
            .map(row -> new DriveWork((UUID)row[0], (UUID)row[1]))
            .filter(work -> connected(work.userId()))
            .toList();
    }

    @Transactional
    public void markFailed(UUID materialId) {
        AutomaticNotesRun run = database.find(AutomaticNotesRun.class, materialId, LockModeType.PESSIMISTIC_WRITE);
        if (run != null && run.state == AutomaticNotesRun.State.QUEUED) {
            run.state = AutomaticNotesRun.State.FAILED;
        }
    }

    private CourseState stateForCourse(UUID userId, UUID courseId) {
        boolean connected = connected(userId);
        List<RunView> runs = database
            .createQuery("""
                    select r from AutomaticNotesRun r join fetch r.material m
                    where m.course.id = :course
                    order by r.queuedAt desc, r.materialId
                    """, AutomaticNotesRun.class)
            .setParameter("course", courseId)
            .setMaxResults(10)
            .getResultList()
            .stream()
            .map(run -> view(userId, run, connected))
            .toList();
        return new CourseState(enabled(courseId), connected, runs);
    }

    private RunView view(UUID userId, AutomaticNotesRun run, boolean connected) {
        UUID noteId = run.noteId;
        String status = run.state.name();
        if ((run.state == AutomaticNotesRun.State.STARTED || run.state == AutomaticNotesRun.State.FAILED) && noteId == null) {
            NotesGeneration current = database.find(NotesGeneration.class, run.materialId);
            if (current != null) {
                NotesGenerationService.Progress progress = generation.progress(userId, current.taskId());
                status = progress.status();
                noteId = progress.noteId();
            }
        } else if (run.state == AutomaticNotesRun.State.QUEUED && !connected) {
            status = "RECONNECT";
        }

        if (noteId != null) {
            status = switch (drive.status(noteId).status()) {
                case SAVED -> "SAVED";
                case FAILED -> "DRIVE_FAILED";
                case NOT_SAVED, LEGACY_TEXT -> "NOTE_READY";
            };
        }

        return new RunView(run.material.getCourse().getId(), run.material.getTitle(), status, noteId, run.queuedAt);
    }

    private boolean enabled(UUID courseId) {
        AutomaticNotesRule rule = database.find(AutomaticNotesRule.class, courseId);
        return rule != null && rule.enabled;
    }

    private boolean connected(UUID userId) {
        return google == null
            || google.connected(userId, ConnectionService.CLASSROOM)
                && google.connected(userId, ConnectionService.DRIVE)
                && google.scopes(userId).contains(GoogleWorkspaceAccess.DRIVE_READ);
    }

    private void requireCourse(UUID userId, UUID courseId) {
        Course course = database.find(Course.class, courseId);
        if (course == null || !course.getUser().getId().equals(userId) || !course.isActive()
                || ClassroomCourseFilter.excludes(course.getTitle())) {
            throw new CourseNotFound();
        }
    }

    private static final class CourseNotFound extends ApiException {
        CourseNotFound() {
            super(HttpStatus.NOT_FOUND, "COURSE_NOT_FOUND", "Course was not found");
        }
    }

    public record CourseState(boolean enabled, boolean googleConnected, List<RunView> runs) {
    }

    public record DriveWork(UUID userId, UUID noteId) {
    }

    public record RunView(UUID courseId, String title, String status, UUID noteId, Instant queuedAt) {
    }
}
