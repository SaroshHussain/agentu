package com.agentu.notes;

import com.agentu.auth.ApiException;
import org.springframework.http.HttpStatus;

class NotesNotFoundException extends ApiException {

    NotesNotFoundException() {
        super(HttpStatus.NOT_FOUND, "NOTE_NOT_FOUND", "Note was not found");
    }
}
