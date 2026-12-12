package com.agentu.solver;

import java.util.UUID;

import com.agentu.auth.CurrentUser;
import com.agentu.auth.InvalidSessionException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/assignments/{id}/draft")
class DraftController {

    private final DraftService drafts;
    private final CurrentUser currentUser;

    DraftController(DraftService drafts, CurrentUser currentUser) {
        this.drafts = drafts;
        this.currentUser = currentUser;
    }

    @PostMapping
    ResponseEntity<DraftService.Submission> start(@PathVariable("id") UUID assignmentId) {
        var submission = drafts.start(userId(), assignmentId);
        return submission.draftId() == null ? ResponseEntity.accepted().body(submission) : ResponseEntity.ok(submission);
    }

    @GetMapping
    DraftService.DraftView get(@PathVariable("id") UUID assignmentId) {
        return drafts.get(userId(), assignmentId);
    }

    private UUID userId() {
        return currentUser.current()
                .orElseThrow(() -> new InvalidSessionException("A valid bearer session is required"))
                .id();
    }
}
