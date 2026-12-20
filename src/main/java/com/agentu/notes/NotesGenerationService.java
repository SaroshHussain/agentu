package com.agentu.notes;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.UUID;

import com.agentu.ai.AIService;
import com.agentu.ai.TaskType;
import com.agentu.auth.ApiException;
import com.agentu.classroom.ClassroomAdapter;
import com.agentu.common.persistence.AiTask;
import com.agentu.common.persistence.CourseMaterial;
import com.agentu.common.persistence.TaskStatus;
import com.agentu.common.persistence.UserAccount;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class NotesGenerationService {

    private final EntityManager database;
    private final ClassroomAdapter classroom;
    private final LectureTextExtractor extractor;
    private final AIService ai;

    NotesGenerationService(EntityManager database, ClassroomAdapter classroom, LectureTextExtractor extractor,
                           AIService ai) {
        this.database = database;
        this.classroom = classroom;
        this.extractor = extractor;
        this.ai = ai;
    }

    @Transactional
    public Submission start(UUID userId, UUID materialId) {
        if (database.find(UserAccount.class, userId, LockModeType.PESSIMISTIC_WRITE) == null) {
            throw new MaterialException(HttpStatus.NOT_FOUND, "MATERIAL_NOT_FOUND", "Lecture material was not found");
        }

        var material = database.createQuery("""
                select m from CourseMaterial m where m.id = :material and m.course.user.id = :user
                """, CourseMaterial.class)
                .setParameter("material", materialId)
                .setParameter("user", userId)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getSingleResultOrNull();
        if (material == null) {
            throw new MaterialException(HttpStatus.NOT_FOUND, "MATERIAL_NOT_FOUND", "Lecture material was not found");
        }

        // The material lock serializes concurrent submissions for this material.
        var generation = database.find(NotesGeneration.class, materialId);
        if (generation != null) {
            if (generation.noteId() != null
                    || database.find(AiTask.class, generation.taskId()).getStatus() != TaskStatus.FAILED) {
                return new Submission(generation.taskId(), generation.noteId());
            }

            UUID taskId = submit(userId, material);
            generation.retry(taskId);
            return new Submission(taskId, null);
        }

        UUID existing = database.createQuery("""
                select n.id from LectureNotes n where n.material.id = :material
                """, UUID.class).setParameter("material", materialId).getSingleResultOrNull();
        if (existing != null) {
            return new Submission(null, existing);
        }

        UUID taskId = submit(userId, material);
        database.persist(new NotesGeneration(materialId, userId, taskId));
        return new Submission(taskId, null);
    }

    @Transactional(readOnly = true)
    public UUID completedNote(UUID userId, UUID taskId) {
        var generation = database.createQuery("""
                select g from NotesGeneration g where g.userId = :user and g.taskId = :task
                """, NotesGeneration.class)
                .setParameter("user", userId)
                .setParameter("task", taskId)
                .getSingleResultOrNull();
        return generation == null ? null : generation.noteId();
    }

    @Transactional(readOnly = true)
    public Progress progress(UUID userId, UUID taskId) {
        var generation = database.createQuery("""
                select g from NotesGeneration g where g.userId = :user and g.taskId = :task
                """, NotesGeneration.class)
                .setParameter("user", userId)
                .setParameter("task", taskId)
                .getSingleResultOrNull();
        var task = database.find(AiTask.class, taskId);
        if (generation == null || task == null) {
            throw new GenerationNotFoundException();
        }
        String status = switch (task.getStatus()) {
            case QUEUED -> "QUEUED";
            case RUNNING -> "RUNNING";
            case FAILED -> "FAILED";
            case DONE -> generation.noteId() == null ? "RUNNING" : "SUCCEEDED";
        };
        return new Progress(taskId.toString(), status, generation.noteId());
    }

    private UUID submit(UUID userId, CourseMaterial material) {
        if (!extractor.supports(material.getContentType())) {
            throw new MaterialException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MATERIAL",
                    "Unsupported lecture file format. Use PDF, DOCX, PPTX, XLSX, or a text file.");
        }

        String text;
        try (var stream = classroom.openMaterial(userId, material.getExternalId())) {
            text = extractor.extract(material.getContentType(), stream);
        } catch (IllegalArgumentException exception) {
            throw new MaterialException(HttpStatus.UNPROCESSABLE_CONTENT, "MATERIAL_UNREADABLE", exception.getMessage());
        } catch (IOException | UncheckedIOException | java.util.NoSuchElementException exception) {
            throw new MaterialException(HttpStatus.UNPROCESSABLE_CONTENT, "MATERIAL_UNREADABLE",
                    "The lecture file could not be opened.");
        }
        return ai.submit(userId, TaskType.NOTES, text);
    }

    record Submission(UUID taskId, UUID noteId) {
    }

    record Progress(String operationId, String status, UUID noteId) {
    }

    static final class MaterialException extends ApiException {

        MaterialException(HttpStatus status, String code, String message) {
            super(status, code, message);
        }
    }

    private static final class GenerationNotFoundException extends ApiException {

        GenerationNotFoundException() {
            super(HttpStatus.NOT_FOUND, "GENERATION_NOT_FOUND", "The notes generation was not found.");
        }
    }
}
