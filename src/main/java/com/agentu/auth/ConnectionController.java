package com.agentu.auth;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Z1 connection endpoints for Classroom, Gmail and Drive.
 *
 * <p>All reads and writes are scoped to the authenticated student, so one account can never see or
 * change another account's connections.</p>
 */
@RestController
@RequestMapping("/api/connections")
class ConnectionController {

    private final CurrentUser currentUser;
    private final ConnectionManager connections;

    ConnectionController(CurrentUser currentUser, ConnectionManager connections) {
        this.currentUser = currentUser;
        this.connections = connections;
    }

    /**
     * Lists Classroom, Gmail and Drive with their connected flag.
     *
     * @return exactly three connection views
     */
    @GetMapping
    public List<AuthDtos.ConnectionView> list() {
        return connections.list(currentUserId());
    }

    /**
     * Connects one service. Repeating the call is safe.
     *
     * @param service wire name, case-insensitive
     * @return the connected service
     */
    @PostMapping("/{service}")
    public AuthDtos.ConnectionView connect(@PathVariable String service) {
        return connections.connect(currentUserId(), service);
    }

    /**
     * Disconnects one service. Repeating the call is safe.
     *
     * @param service wire name, case-insensitive
     */
    @DeleteMapping("/{service}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void disconnect(@PathVariable String service) {
        connections.disconnect(currentUserId(), service);
    }

    private java.util.UUID currentUserId() {
        return currentUser.current()
                .orElseThrow(() -> new InvalidSessionException("No user is signed in"))
                .id();
    }
}
