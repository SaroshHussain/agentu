package com.agentu.notes;

import java.time.Clock;
import java.util.UUID;

import com.agentu.common.event.NotesReadyEvent;
import com.agentu.common.persistence.AiTask;
import com.agentu.common.persistence.CourseMaterial;
import com.agentu.common.persistence.LectureNotes;
import com.agentu.common.persistence.TaskStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
class NotesCompletion {

    private static final Logger log = LoggerFactory.getLogger(NotesCompletion.class);

    private final EntityManager database;
    private final TransactionTemplate transactions;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    NotesCompletion(EntityManager database, TransactionTemplate transactions,
                    ApplicationEventPublisher events, Clock clock) {
        this.database = database;
        this.transactions = transactions;
        this.events = events;
        this.clock = clock;
    }

    // M2 persists completion but exposes no completion callback. Only finalize completed notes tasks here.
    @Scheduled(fixedDelayString = "${agentu.notes.finalize-delay:250ms}")
    public void persistCompletedNotes() {
        var materials = database.createQuery("""
                select g.materialId from NotesGeneration g
                where g.noteId is null and exists (
                    select t.id from AiTask t where t.id = g.taskId and t.status = :status
                )
                order by g.materialId
                """, UUID.class)
                .setParameter("status", TaskStatus.DONE)
                .getResultList();

        for (UUID materialId : materials) {
            try {
                var ready = transactions.execute(transaction -> persist(materialId));
                if (ready != null) {
                    events.publishEvent(ready);
                }
            } catch (RuntimeException exception) {
                log.warn("Could not finalize notes for material {}", materialId, exception);
            }
        }
    }

    private NotesReadyEvent persist(UUID materialId) {
        var generation = database.find(NotesGeneration.class, materialId, LockModeType.PESSIMISTIC_WRITE);
        if (generation == null || generation.noteId() != null) {
            return null;
        }
        var task = database.find(AiTask.class, generation.taskId());
        if (task == null || task.getStatus() != TaskStatus.DONE) {
            return null;
        }

        var material = database.getReference(CourseMaterial.class, materialId);
        var note = new LectureNotes(material, NotesContent.structured(task.getResult(), task.getInput()), clock.instant());
        database.persist(note);
        generation.complete(note.getId());
        return new NotesReadyEvent(generation.userId(), note.getId());
    }
}
