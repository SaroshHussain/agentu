package com.agentu.job;

import com.agentu.auth.ApiException;
import org.springframework.http.HttpStatus;

/** Raised when a job id is unknown, or belongs to a different student. */
class JobNotFoundException extends ApiException {

    JobNotFoundException() {
        super(HttpStatus.NOT_FOUND, "JOB_NOT_FOUND", "The requested job does not exist");
    }
}
