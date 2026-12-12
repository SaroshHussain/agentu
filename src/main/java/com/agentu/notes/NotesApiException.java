package com.agentu.notes;

import com.agentu.auth.ApiException;
import org.springframework.http.HttpStatus;

class NotesApiException extends ApiException {

    NotesApiException(HttpStatus status, String code, String message) {
        super(status, code, message);
    }
}
