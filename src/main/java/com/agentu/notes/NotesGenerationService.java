package com.agentu.notes;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import com.agentu.ai.AIService;
import com.agentu.ai.AiTaskCompletedEvent;
import com.agentu.ai.TaskType;
import com.agentu.common.event.NotesReadyEvent;
import com.agentu.common.persistence.AiTask;
import com.agentu.common.persistence.CourseMaterial;
import com.agentu.common.persistence.LectureNotes;
import com.agentu.common.persistence.TaskStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Service
class NotesGenerationService {

    private final EntityManager database;
    private final AIService ai;
    private final LectureTextReader reader;
    private final ApplicationEventPublisher events;
    private final ObjectMapper json;
    private final Clock clock;

    NotesGenerationService(EntityManager database, AIService ai, LectureTextReader reader,
                           ApplicationEventPublisher events, ObjectMapper json, Clock clock) {
        this.database = database;
        this.ai = ai;
        this.reader = reader;
        this.events = events;
        this.json = json;
        this.clock = clock;
    }

    @Transactional
    public UUID queue(UUID userId, UUID materialId) {
        var material = database.createQuery("""
                select m from CourseMaterial m where m.id = :id and m.course.user.id = :user
                """, CourseMaterial.class)
                .setParameter("id", materialId)
                .setParameter("user", userId)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getSingleResultOrNull();
        if (material == null) {
            throw new NotesApiException(HttpStatus.NOT_FOUND, "MATERIAL_NOT_FOUND", "Lecture material was not found.");
        }
        reader.requireSupported(material);
        var generation = database.find(NotesGeneration.class, materialId);
        if (generation != null) {
            var task = database.find(AiTask.class, generation.taskId());
            if (task != null && task.getStatus() != TaskStatus.FAILED) {
                return generation.taskId();
            }
        }

        UUID taskId = ai.submit(userId, TaskType.NOTES, reader.read(userId, material));
        if (generation == null) {
            database.persist(new NotesGeneration(materialId, taskId));
        } else {
            generation.replaceTask(taskId);
        }
        return taskId;
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void saveFinishedNotes(AiTaskCompletedEvent event) {
        if (event.type() != TaskType.NOTES) {
            return;
        }
        var generation = database.createQuery("""
                select g from NotesGeneration g where g.taskId = :task
                """, NotesGeneration.class)
                .setParameter("task", event.taskId())
                .getSingleResultOrNull();
        if (generation == null) {
            return;
        }
        var material = database.find(CourseMaterial.class, generation.materialId());
        var existing = database.createQuery("""
                select n from LectureNotes n where n.material.id = :material
                """, LectureNotes.class)
                .setParameter("material", material.getId())
                .getSingleResultOrNull();
        if (existing != null) {
            return;
        }
        NotesContent content;
        try {
            content = NotesContent.fromGenerated(event.result(), json);
        } catch (JacksonException | IllegalArgumentException exception) {
            throw new AiTaskCompletedEvent.RejectedResultException(exception);
        }
        var notes = new LectureNotes(material, json.writeValueAsString(content), Instant.now(clock));
        database.persist(notes);
        events.publishEvent(new NotesReadyEvent(material.getCourse().getUser().getId(), notes.getId()));
    }
}
