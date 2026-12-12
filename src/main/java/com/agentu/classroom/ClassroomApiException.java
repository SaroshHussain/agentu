package com.agentu.classroom;

import com.agentu.auth.ApiException;
import org.springframework.http.HttpStatus;

class ClassroomApiException extends ApiException {

    ClassroomApiException(String resource) {
        super(HttpStatus.NOT_FOUND, "NOT_FOUND", resource + " was not found");
    }
}
