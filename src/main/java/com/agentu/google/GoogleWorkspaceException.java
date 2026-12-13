package com.agentu.google;

import com.agentu.auth.ApiException;
import org.springframework.http.HttpStatus;

public class GoogleWorkspaceException extends ApiException {
    public GoogleWorkspaceException() {
        super(HttpStatus.BAD_GATEWAY, "GOOGLE_WORKSPACE_UNAVAILABLE", "Google Workspace could not complete the request.");
    }
}
