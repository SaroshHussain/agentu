package com.agentu.notes;

import com.agentu.auth.CurrentUser;
import com.agentu.auth.InvalidSessionException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/courses/{courseId}/automatic-notes")
class AutomaticNotesController {
    private final AutomaticNotes notes;
    private final CurrentUser user;

    AutomaticNotesController(AutomaticNotes notes, CurrentUser user) {
        this.notes = notes;
        this.user = user;
    }

    @GetMapping
    AutomaticNotes.CourseState get(@PathVariable UUID courseId) {
        return notes.state(userId(), courseId);
    }

    @PutMapping
    AutomaticNotes.CourseState update(@PathVariable UUID courseId, @Valid @RequestBody Update update) {
        return notes.setEnabled(userId(), courseId, update.enabled());
    }

    private UUID userId() {
        return user.current()
                .orElseThrow(() -> new InvalidSessionException("A valid bearer session is required"))
                .id();
    }

    record Update(@NotNull Boolean enabled) {
    }
}
