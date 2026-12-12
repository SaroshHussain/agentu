package com.agentu.notes;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.agentu.common.persistence.LectureNotes;
import com.agentu.common.sample.SampleIds;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(readOnly = true)
class DatabaseNotesQuery implements NotesQuery {

    private static final Details SAMPLE = new Details(
            SampleIds.NOTES, SampleIds.COURSE, SampleIds.MATERIAL, "Software Design",
            "Cohesion measures how closely a module's responsibilities are related.",
            Instant.parse("2026-12-11T09:00:00Z"));

    private static final String OWNED_NOTES = """
            select n from LectureNotes n join fetch n.material m join fetch m.course c
            where c.user.id = :userId
            """;

    private final EntityManager database;

    DatabaseNotesQuery(EntityManager database) {
        this.database = database;
    }

    @Override
    public List<Details> list(UUID userId) {
        if (SampleIds.USER.equals(userId)) {
            return List.of(SAMPLE);
        }
        return database.createQuery(OWNED_NOTES + " order by n.createdAt desc, n.id", LectureNotes.class)
                .setParameter("userId", userId)
                .getResultList().stream()
                .map(DatabaseNotesQuery::details)
                .toList();
    }

    @Override
    public Optional<Details> findById(UUID userId, UUID notesId) {
        if (SampleIds.USER.equals(userId)) {
            return Optional.of(SAMPLE).filter(note -> note.id().equals(notesId));
        }
        return Optional.ofNullable(database.createQuery(OWNED_NOTES + " and n.id = :notesId", LectureNotes.class)
                        .setParameter("userId", userId)
                        .setParameter("notesId", notesId)
                        .getSingleResultOrNull())
                .map(DatabaseNotesQuery::details);
    }

    private static Details details(LectureNotes note) {
        var material = note.getMaterial();
        return new Details(note.getId(), material.getCourse().getId(), material.getId(),
                material.getTitle(), note.getContent(), note.getCreatedAt());
    }
}
