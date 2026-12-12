package com.agentu.quiz;

import com.agentu.common.event.NotesReadyEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
class NotesReadyQuizListener {

    private static final Logger log = LoggerFactory.getLogger(NotesReadyQuizListener.class);

    private final QuizGenerationService quizzes;

    NotesReadyQuizListener(QuizGenerationService quizzes) {
        this.quizzes = quizzes;
    }

    @Async
    @EventListener
    public void generateQuiz(NotesReadyEvent ready) {
        try {
            quizzes.generate(ready.userId(), ready.notesId());
        } catch (QuizApiException exception) {
            if (exception.status() != HttpStatus.NOT_FOUND) {
                log.warn("Quiz generation failed for notes {} ({})", ready.notesId(), exception.code());
            }
        }
    }
}
