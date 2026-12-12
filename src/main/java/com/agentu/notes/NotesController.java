package com.agentu.notes;

import java.util.List;
import java.util.UUID;

import com.agentu.auth.CurrentUser;
import com.agentu.auth.InvalidSessionException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notes")
class NotesController {

    private final CurrentUser currentUser;
    private final NotesGenerationService generation;
    private final NotesLibrary notes;
    private final NotesDriveService drive;

    NotesController(CurrentUser currentUser, NotesGenerationService generation, NotesLibrary notes,
                    NotesDriveService drive) {
        this.currentUser = currentUser;
        this.generation = generation;
        this.notes = notes;
        this.drive = drive;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    GenerationResponse generate(@Valid @RequestBody GenerateRequest request) {
        return new GenerationResponse(generation.queue(userId(), request.materialId()));
    }

    @GetMapping
    List<NotesLibrary.View> list(@RequestParam(required = false) UUID courseId,
                                 @RequestParam(required = false) String q) {
        return notes.search(userId(), courseId, q);
    }

    @GetMapping("/{id}")
    NotesLibrary.View get(@PathVariable UUID id) {
        return notes.get(userId(), id);
    }

    @PostMapping("/{id}/save-to-drive")
    NotesLibrary.View saveToDrive(@PathVariable UUID id) {
        return drive.save(userId(), id);
    }

    private UUID userId() {
        return currentUser.current()
                .orElseThrow(() -> new InvalidSessionException("A valid bearer session is required"))
                .id();
    }

    record GenerateRequest(@NotNull UUID materialId) {
    }

    record GenerationResponse(UUID taskId) {
    }
}
