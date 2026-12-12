package com.agentu.quiz;

import java.util.UUID;

import com.agentu.ai.AIService;
import com.agentu.ai.TaskType;
import com.agentu.common.event.QuizReadyEvent;
import com.agentu.notes.NotesQuery;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Service
class QuizGenerationService {

    private final QuizLibrary quizzes;
    private final NotesQuery notes;
    private final AIService ai;
    private final ObjectMapper json;
    private final ApplicationEventPublisher events;

    QuizGenerationService(QuizLibrary quizzes, NotesQuery notes, AIService ai, ObjectMapper json,
                          ApplicationEventPublisher events) {
        this.quizzes = quizzes;
        this.notes = notes;
        this.ai = ai;
        this.json = json;
        this.events = events;
    }

    QuizDtos.QuizView generate(UUID userId, UUID notesId) {
        return quizzes.byNotes(userId, notesId).orElseGet(() -> generateNew(userId, notesId));
    }

    private QuizDtos.QuizView generateNew(UUID userId, UUID notesId) {
        var note = notes.findById(userId, notesId).orElseThrow(QuizApiException::missingNotes);
        GeneratedQuiz generated;
        try {
            generated = json.readValue(ai.run(TaskType.QUIZ, note.content()), GeneratedQuiz.class);
        } catch (JacksonException | IllegalArgumentException exception) {
            throw invalidOutput();
        }
        if (generated == null) {
            throw invalidOutput();
        }

        var saved = quizzes.save(userId, notesId, generated);
        if (saved.created()) {
            events.publishEvent(new QuizReadyEvent(userId, saved.quiz().id()));
        }
        return saved.quiz();
    }

    private QuizApiException invalidOutput() {
        return new QuizApiException(HttpStatus.BAD_GATEWAY, "INVALID_QUIZ_OUTPUT",
                "The AI provider did not return a usable quiz.");
    }
}
