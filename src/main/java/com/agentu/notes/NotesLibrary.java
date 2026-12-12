package com.agentu.notes;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import com.agentu.common.persistence.LectureNotes;
import com.agentu.common.persistence.LectureNotes.DriveStatus;
import com.agentu.common.sample.SampleIds;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
class NotesLibrary implements NotesQuery {

    private static final Details SAMPLE = new Details(
            SampleIds.NOTES, SampleIds.COURSE, SampleIds.MATERIAL, "Software Design",
            "Cohesion measures how closely a module's responsibilities are related.",
            Instant.parse("2026-12-11T09:00:00Z"));

    private final EntityManager database;
    private final ObjectMapper json;

    NotesLibrary(EntityManager database, ObjectMapper json) {
        this.database = database;
        this.json = json;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Details> list(UUID userId) {
        if (SampleIds.USER.equals(userId)) {
            return List.of(SAMPLE);
        }
        return notesByCourse(userId, null).stream().map(this::details).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Details> findById(UUID userId, UUID notesId) {
        if (SampleIds.USER.equals(userId)) {
            return SAMPLE.id().equals(notesId) ? Optional.of(SAMPLE) : Optional.empty();
        }
        return Optional.ofNullable(ownedNotes(userId, notesId).getSingleResultOrNull()).map(this::details);
    }

    @Transactional(readOnly = true)
    public List<View> search(UUID userId, UUID courseId, String query) {
        String term = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
        return notesByCourse(userId, courseId).stream().map(this::view)
                .filter(note -> term.isEmpty()
                        || note.title().toLowerCase(Locale.ROOT).contains(term)
                        || note.content().studyText().toLowerCase(Locale.ROOT).contains(term))
                .toList();
    }

    @Transactional(readOnly = true)
    public View get(UUID userId, UUID notesId) {
        return view(requireNotes(ownedNotes(userId, notesId)));
    }

    LectureNotes lock(UUID userId, UUID notesId) {
        return requireNotes(ownedNotes(userId, notesId).setLockMode(LockModeType.PESSIMISTIC_WRITE));
    }

    private List<LectureNotes> notesByCourse(UUID userId, UUID courseId) {
        String courseFilter = courseId == null ? "" : " and m.course.id = :course";
        var query = database.createQuery("""
                select n from LectureNotes n join fetch n.material m
                where m.course.user.id = :user
                """ + courseFilter + " order by n.createdAt desc, n.id", LectureNotes.class)
                .setParameter("user", userId);
        if (courseId != null) {
            query.setParameter("course", courseId);
        }
        return query.getResultList();
    }

    private TypedQuery<LectureNotes> ownedNotes(UUID userId, UUID notesId) {
        return database.createQuery("""
                select n from LectureNotes n join fetch n.material m
                where n.id = :id and m.course.user.id = :user
                """, LectureNotes.class)
                .setParameter("id", notesId)
                .setParameter("user", userId);
    }

    private LectureNotes requireNotes(TypedQuery<LectureNotes> query) {
        LectureNotes notes = query.getSingleResultOrNull();
        if (notes == null) {
            throw new NotesApiException(HttpStatus.NOT_FOUND, "NOTES_NOT_FOUND", "Lecture notes were not found.");
        }
        return notes;
    }

    private Details details(LectureNotes notes) {
        var material = notes.getMaterial();
        return new Details(notes.getId(), material.getCourse().getId(), material.getId(), material.getTitle(),
                NotesContent.fromStored(notes.getContent(), json).studyText(), notes.getCreatedAt());
    }

    View view(LectureNotes notes) {
        var material = notes.getMaterial();
        return new View(notes.getId(), material.getCourse().getId(), material.getId(), material.getTitle(),
                material.getFileName(), notes.getCreatedAt(), NotesContent.fromStored(notes.getContent(), json),
                notes.getDriveStatus(), notes.getDriveFileId());
    }

    record View(UUID id, UUID courseId, UUID materialId, String title, String sourceFile, Instant createdAt,
                NotesContent content, DriveStatus driveStatus, String driveFileId) {
    }
}
