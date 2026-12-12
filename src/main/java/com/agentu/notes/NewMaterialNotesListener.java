package com.agentu.notes;

import com.agentu.common.event.NewMaterialEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
class NewMaterialNotesListener {

    private static final Logger log = LoggerFactory.getLogger(NewMaterialNotesListener.class);

    private final NotesGenerationService generation;

    NewMaterialNotesListener(NotesGenerationService generation) {
        this.generation = generation;
    }

    @Async
    @EventListener
    public void discover(NewMaterialEvent event) {
        try {
            generation.start(event.userId(), event.materialId());
        } catch (NotesGenerationService.MaterialException exception) {
            log.info("Skipped automatic notes for material {} ({})", event.materialId(), exception.code());
        } catch (RuntimeException exception) {
            log.warn("Could not start automatic notes for material {}", event.materialId(), exception);
        }
    }
}
