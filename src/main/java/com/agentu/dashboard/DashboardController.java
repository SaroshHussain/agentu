package com.agentu.dashboard;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.agentu.assignment.AssignmentQuery;
import com.agentu.auth.CurrentUser;
import com.agentu.auth.InvalidSessionException;
import com.agentu.classroom.ClassroomCourseFilter;
import com.agentu.common.persistence.AssignmentStatus;
import com.agentu.common.persistence.Course;
import com.agentu.common.persistence.CourseMaterial;
import com.agentu.job.JobQuery;
import com.agentu.notes.AutomaticNotes;
import com.agentu.notes.NotesContent;
import com.agentu.notes.NotesDriveService;
import com.agentu.notes.NotesNotFoundException;
import com.agentu.notes.NotesQuery;
import jakarta.persistence.EntityManager;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DashboardController {

    private final CurrentUser currentUser;
    private final JobQuery jobs;
    private final AssignmentQuery assignments;
    private final NotesQuery notes;
    private final NotesDriveService drive;
    private final EntityManager database;
    private final ClassroomDashboardCache classroomCache;
    private final AutomaticNotes automaticNotes;

    public DashboardController(CurrentUser currentUser, JobQuery jobs, AssignmentQuery assignments,
            NotesQuery notes, NotesDriveService drive, EntityManager database,
            ClassroomDashboardCache classroomCache, AutomaticNotes automaticNotes) {
        this.currentUser = currentUser;
        this.jobs = jobs;
        this.assignments = assignments;
        this.notes = notes;
        this.drive = drive;
        this.database = database;
        this.classroomCache = classroomCache;
        this.automaticNotes = automaticNotes;
    }

    @GetMapping("/api/dashboard")
    public DashboardView dashboard() {
        var profile = currentUser.current()
                .orElseThrow(() -> new InvalidSessionException("A valid bearer session is required"));
        UUID userId = profile.id();
        Instant refreshedAt = profile.classroomSyncedAt();
        ClassroomDashboardCache.Snapshot classroom = classroomCache.get(userId, refreshedAt).orElseGet(() -> {
            List<CourseView> courseViews = database.createQuery("""
                    select c from Course c where c.user.id = :user order by c.title, c.id
                    """, Course.class)
                    .setParameter("user", userId)
                    .getResultList().stream()
                    .map(course -> new CourseView(course.getId(), course.getTitle(), course.isActive()))
                    .toList();
            List<MaterialView> materialViews = database.createQuery("""
                    select m from CourseMaterial m join fetch m.course c
                    where c.user.id = :user order by c.title, m.title, m.id
                    """, CourseMaterial.class)
                    .setParameter("user", userId)
                    .getResultList().stream()
                    .map(material -> new MaterialView(material.getId(), material.getCourse().getId(),
                            material.getFileName(), material.getContentType(), material.getTitle(),
                            material.getLectureKey()))
                    .toList();
            List<AssignmentView> assignmentViews = assignments.list(userId).stream()
                    .map(item -> new AssignmentView(item.id(), item.title(), item.courseId(), item.dueAt(),
                            item.status() == AssignmentStatus.SUBMITTED))
                    .toList();
            var snapshot = new ClassroomDashboardCache.Snapshot(
                    refreshedAt, courseViews, assignmentViews, materialViews);
            classroomCache.put(userId, snapshot);
            return snapshot;
        });
        List<JobView> jobViews = jobs.list(userId).stream()
                .map(job -> new JobView(job.id(), job.role(), job.company(), job.location(), job.employmentType(),
                        job.receivedAt(), job.requirements(), job.skills(), job.originalEmail(), job.applyUrl()))
                .toList();
        Set<UUID> excludedCourses = classroom.courses().stream()
                .filter(course -> ClassroomCourseFilter.excludes(course.name()))
                .map(CourseView::id)
                .collect(Collectors.toSet());
        List<NoteView> noteViews = notes.list(userId).stream()
                .filter(note -> !excludedCourses.contains(note.courseId()))
                .map(this::noteView)
                .toList();
        return new DashboardView(classroom.refreshedAt(), jobViews,
                classroom.courses().stream().filter(course -> !excludedCourses.contains(course.id())).toList(),
                classroom.assignments().stream().filter(item -> !excludedCourses.contains(item.courseId())).toList(),
                classroom.materials().stream().filter(item -> !excludedCourses.contains(item.courseId())).toList(),
                noteViews, automaticNotes.recent(userId));
    }

    public NoteView noteView(NotesQuery.Details note) {
        NotesDriveService.SaveStatus save = drive.status(note.id());
        boolean inDrive = (save.status() == NotesDriveService.Status.SAVED
                || save.status() == NotesDriveService.Status.LEGACY_TEXT) && !isDemoFile(save.fileId());
        String driveStatus = save.status() == NotesDriveService.Status.FAILED ? "FAILED"
                : inDrive ? save.status().name() : "LOCAL";
        String driveUrl = inDrive
                ? "https://drive.google.com/open?id=" + URLEncoder.encode(save.fileId(), StandardCharsets.UTF_8)
                : null;
        CourseMaterial material = database.find(CourseMaterial.class, note.materialId());
        String source = material == null ? note.title() : material.getFileName();
        return new NoteView(note.id(), note.title(), note.courseId(), note.materialId(), source, note.createdAt(),
                NotesContent.sections(note.content()), driveStatus, driveUrl);
    }

    public NoteView note(UUID userId, UUID noteId) {
        return notes.findById(userId, noteId).map(this::noteView).orElseThrow(NotesNotFoundException::new);
    }

    private boolean isDemoFile(String fileId) {
        return fileId == null || fileId.startsWith("sample-drive-");
    }

    public record DashboardView(Instant refreshedAt, List<JobView> jobs, List<CourseView> courses,
            List<AssignmentView> assignments, List<MaterialView> materials, List<NoteView> notes,
            List<AutomaticNotes.RunView> automationRuns) {
    }

    public record JobView(UUID id, String title, String company, String location, String type, Instant receivedAt,
            String summary, String skills, String originalEmail, String applyUrl) {
    }

    public record CourseView(UUID id, String name, boolean active) {
        public CourseView(UUID id, String name) {
            this(id, name, true);
        }
    }

    public record AssignmentView(UUID id, String title, UUID courseId, Instant dueAt, boolean submitted) {
    }

    public record MaterialView(UUID id, UUID courseId, String fileName, String mimeType, String title, String lectureKey) {
    }

    public record NoteView(UUID id, String title, UUID courseId, UUID materialId, String sourceFile, Instant createdAt,
            NotesContent.Sections content, String driveStatus, String driveUrl) {
    }
}
