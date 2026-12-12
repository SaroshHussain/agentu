package com.agentu.notes;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.agentu.auth.ApiValidationException;
import com.agentu.auth.CurrentUser;
import com.agentu.auth.InvalidSessionException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notes")
class NotesController {

    private final CurrentUser currentUser;
    private final NotesQuery notes;
    private final NotesDriveService drive;
    private final NotesGenerationService generation;

    NotesController(CurrentUser currentUser, NotesQuery notes, NotesDriveService drive,
                    NotesGenerationService generation) {
        this.currentUser = currentUser;
        this.notes = notes;
        this.drive = drive;
        this.generation = generation;
    }

    @PostMapping
    ResponseEntity<NotesGenerationService.Submission> generate(@RequestBody GenerationRequest request) {
        if (request.materialId() == null) {
            throw new ApiValidationException("materialId is required");
        }
        var submission = generation.start(userId(), request.materialId());
        return submission.taskId() == null ? ResponseEntity.ok(submission) : ResponseEntity.accepted().body(submission);
    }

    @GetMapping
    List<NoteView> list(@RequestParam(required = false) UUID courseId, @RequestParam(defaultValue = "") String q,
                        @RequestParam(required = false) UUID taskId) {
        String term = q.strip().toLowerCase(Locale.ROOT);
        UUID user = userId();
        UUID noteId = taskId == null ? null : generation.completedNote(user, taskId);
        if (taskId != null && noteId == null) {
            return List.of();
        }
        return notes.list(user).stream()
                .filter(note -> noteId == null || noteId.equals(note.id()))
                .filter(note -> courseId == null || courseId.equals(note.courseId()))
                .filter(note -> term.isEmpty() || contains(note.title(), term) || contains(note.content(), term))
                .map(this::view)
                .toList();
    }

    @GetMapping("/{id}")
    NoteView find(@PathVariable UUID id) {
        return notes.findById(userId(), id).map(this::view).orElseThrow(NotesNotFoundException::new);
    }

    @PostMapping("/{id}/save-to-drive")
    NotesDriveService.SaveStatus saveToDrive(@PathVariable UUID id) {
        return drive.save(userId(), id);
    }

    private NoteView view(NotesQuery.Details note) {
        return new NoteView(note.id(), note.courseId(), note.materialId(), note.title(), note.content(),
                note.createdAt(), drive.status(note.id()));
    }

    private boolean contains(String text, String term) {
        return text.toLowerCase(Locale.ROOT).contains(term);
    }

    private UUID userId() {
        return currentUser.current()
                .orElseThrow(() -> new InvalidSessionException("A valid bearer session is required"))
                .id();
    }

    record NoteView(UUID id, UUID courseId, UUID materialId, String title, String content, Instant createdAt,
                    NotesDriveService.SaveStatus drive) {
    }

    record GenerationRequest(UUID materialId) {
    }
}
