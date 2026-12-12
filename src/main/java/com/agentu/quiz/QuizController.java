package com.agentu.quiz;

import java.util.List;
import java.util.UUID;

import com.agentu.auth.CurrentUser;
import com.agentu.auth.InvalidSessionException;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/quizzes")
class QuizController {

    private final CurrentUser currentUser;
    private final QuizGenerationService generation;
    private final QuizLibrary quizzes;

    QuizController(CurrentUser currentUser, QuizGenerationService generation, QuizLibrary quizzes) {
        this.currentUser = currentUser;
        this.generation = generation;
        this.quizzes = quizzes;
    }

    @PostMapping
    QuizDtos.QuizView generate(@Valid @RequestBody QuizDtos.GenerateRequest request) {
        return generation.generate(userId(), request.notesId());
    }

    @GetMapping
    List<QuizQuery.Summary> list(@RequestParam(required = false) UUID courseId) {
        return quizzes.listByCourse(userId(), courseId);
    }

    @GetMapping("/{id}")
    QuizDtos.QuizView get(@PathVariable UUID id) {
        return quizzes.get(userId(), id);
    }

    @PostMapping("/{id}/answers")
    QuizDtos.Score score(@PathVariable UUID id, @Valid @RequestBody QuizDtos.SubmitRequest request) {
        return quizzes.score(userId(), id, request.answers());
    }

    private UUID userId() {
        return currentUser.current()
                .orElseThrow(() -> new InvalidSessionException("A valid bearer session is required"))
                .id();
    }
}
