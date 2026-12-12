package com.agentu.notes;

import com.agentu.common.event.NewMaterialEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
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
    public void prepareNotes(NewMaterialEvent event) {
        try {
            generation.queue(event.userId(), event.materialId());
        } catch (NotesApiException error) {
            if (error.status() != HttpStatus.UNSUPPORTED_MEDIA_TYPE) {
                log.warn("Could not queue notes for material {} ({})", event.materialId(), error.code());
            }
        }
    }
}
