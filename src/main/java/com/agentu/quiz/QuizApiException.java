package com.agentu.quiz;

import com.agentu.auth.ApiException;
import org.springframework.http.HttpStatus;

class QuizApiException extends ApiException {

    QuizApiException(HttpStatus status, String code, String message) {
        super(status, code, message);
    }

    static QuizApiException missingNotes() {
        return new QuizApiException(HttpStatus.NOT_FOUND, "NOTES_NOT_FOUND", "Lecture notes were not found.");
    }

    static QuizApiException missingQuiz() {
        return new QuizApiException(HttpStatus.NOT_FOUND, "QUIZ_NOT_FOUND", "The quiz was not found.");
    }
}
