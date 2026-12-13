package com.agentu.notes;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.agentu.auth.ApiValidationException;
import com.agentu.auth.CurrentUser;
import com.agentu.auth.InvalidSessionException;
import com.agentu.dashboard.DashboardController;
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
    private final DashboardController dashboard;


    NotesController(CurrentUser currentUser, NotesQuery notes, NotesDriveService drive,
                    NotesGenerationService generation, DashboardController dashboard) {
        this.currentUser = currentUser;
        this.notes = notes;
        this.drive = drive;
        this.generation = generation;
        this.dashboard = dashboard;
    }

    @PostMapping
    ResponseEntity<GenerationResponse> generate(@RequestBody GenerationRequest request) {
        if (request.materialId() == null) {
            throw new ApiValidationException("materialId is required");
        }
        UUID user = userId();
        var submission = generation.start(user, request.materialId());
        if (submission.noteId() != null) {
            return ResponseEntity.ok(new GenerationResponse(submission.taskId(), submission.noteId(), null, "SUCCEEDED",
                    dashboard.note(user, submission.noteId())));
        }
        return ResponseEntity.accepted().body(new GenerationResponse(submission.taskId(), null,
                submission.taskId().toString(), "QUEUED", null));
    }

    @GetMapping("/generation")
    GenerationResponse progress(@RequestParam UUID operationId) {
        UUID user = userId();
        var progress = generation.progress(user, operationId);
        var note = progress.noteId() == null ? null : dashboard.note(user, progress.noteId());
        return new GenerationResponse(operationId, progress.noteId(), progress.operationId(), progress.status(), note);
    }

    @PostMapping("/drive-retry")
    DashboardController.NoteView retryDrive(@RequestBody DriveRetryRequest request) {
        if (request.noteId() == null) {
            throw new ApiValidationException("noteId is required");
        }
        UUID user = userId();
        drive.save(user, request.noteId());
        return dashboard.note(user, request.noteId());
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

    record GenerationResponse(UUID taskId, UUID noteId, String operationId, String status,
            DashboardController.NoteView note) {
    }

    record DriveRetryRequest(UUID noteId) {
    }
}
