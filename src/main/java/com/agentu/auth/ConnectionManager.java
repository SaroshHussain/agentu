package com.agentu.auth;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.agentu.auth.persistence.AccountConnectionRepository;
import com.agentu.auth.persistence.UserAccountRepository;
import com.agentu.common.persistence.AccountConnection;
import com.agentu.common.persistence.ConnectionService;
import com.agentu.common.persistence.UserAccount;
import com.agentu.google.GoogleWorkspaceAccess;
import org.springframework.beans.factory.ObjectProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads and changes the Classroom, Gmail and Drive connection flags for one user.
 *
 * <p>Connect and disconnect are idempotent, so a retry after a dropped response cannot create a
 * second row. The unique constraint on {@code (user_id, service)} is the database backstop.</p>
 */
@Service
class ConnectionManager {

    private static final Logger log = LoggerFactory.getLogger(ConnectionManager.class);

    private final UserAccountRepository users;
    private final AccountConnectionRepository connections;

    private final ObjectProvider<GoogleWorkspaceAccess> workspace;

    ConnectionManager(UserAccountRepository users, AccountConnectionRepository connections,
                      ObjectProvider<GoogleWorkspaceAccess> workspace) {
        this.users = users;
        this.connections = connections;
        this.workspace = workspace;
    }

    /**
     * Lists all three services in enum order, including the ones that are not connected.
     *
     * @param userId signed-in user
     * @return exactly three connection views
     */
    @Transactional(readOnly = true)
    public List<AuthDtos.ConnectionView> list(UUID userId) {
        Objects.requireNonNull(userId, "userId");
        UserAccount user = requireUser(userId);

        GoogleWorkspaceAccess google = workspace.getIfAvailable();
        if (google != null) {
            return Arrays.stream(ConnectionService.values())
                    .map(service -> {
                        boolean connected = google.connected(userId, service);
                        return new AuthDtos.ConnectionView(wireName(service), connected,
                                connected ? user.getEmail() : null);
                    }).toList();
        }
        Map<ConnectionService, AccountConnection> rows = connections.findByUser_Id(userId).stream()
                .collect(Collectors.toMap(
                        AccountConnection::getService,
                        Function.identity(),
                        (left, right) -> left));

        List<AuthDtos.ConnectionView> views = Arrays.stream(ConnectionService.values())
                .map(service -> {
                    AccountConnection row = rows.get(service);
                    boolean connected = row != null && row.isConnected();
                    return new AuthDtos.ConnectionView(
                            wireName(service),
                            connected,
                            connected ? user.getEmail() : null);
                })
                .toList();

        // Postcondition: the client always receives one entry per known service.
        assert views.size() == ConnectionService.values().length;
        return views;
    }

    /**
     * Connects a service. Calling it again for an already-connected service changes nothing.
     *
     * @param userId signed-in user
     * @param serviceName wire name from the path, case-insensitive
     * @return the connected service
     */
    @Transactional
    public AuthDtos.ConnectionView connect(UUID userId, String serviceName) {
        Objects.requireNonNull(userId, "userId");
        ConnectionService service = parse(serviceName);
        UserAccount user = requireUser(userId);

        GoogleWorkspaceAccess google = workspace.getIfAvailable();
        if (google != null) {
            google.connect(userId, service);
            return new AuthDtos.ConnectionView(wireName(service), true, user.getEmail());
        }
        Optional<AccountConnection> existing = connections.findByUser_IdAndService(userId, service);
        if (existing.isPresent() && existing.get().isConnected()) {
            return new AuthDtos.ConnectionView(wireName(service), true, user.getEmail());
        }

        // A stale disconnected row is replaced so the invariant stays "one row per user and service".
        existing.ifPresent(connections::delete);
        connections.save(new AccountConnection(user, service, true));

        assert connections.findByUser_IdAndService(userId, service)
                .map(AccountConnection::isConnected)
                .orElse(false);
        log.info("Connected service {} for user {}", service, userId);
        return new AuthDtos.ConnectionView(wireName(service), true, user.getEmail());
    }

    /**
     * Disconnects a service. Disconnecting twice is safe.
     *
     * @param userId signed-in user
     * @param serviceName wire name from the path, case-insensitive
     */
    @Transactional
    public void disconnect(UUID userId, String serviceName) {
        Objects.requireNonNull(userId, "userId");
        ConnectionService service = parse(serviceName);
        requireUser(userId);

        GoogleWorkspaceAccess google = workspace.getIfAvailable();
        if (google != null) {
            google.disconnect(userId, service);
            return;
        }
        long removed = connections.deleteByUser_IdAndService(userId, service);
        log.info("Disconnected service {} for user {} ({} row(s) removed)", service, userId, removed);
    }

    private UserAccount requireUser(UUID userId) {
        return users.findById(userId)
                .orElseThrow(() -> new InvalidSessionException("The signed-in account no longer exists"));
    }

    private static ConnectionService parse(String rawService) {
        if (rawService == null || rawService.isBlank()) {
            throw new UnknownServiceException("A service name is required");
        }
        try {
            return ConnectionService.valueOf(rawService.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new UnknownServiceException("Unknown service: " + rawService.trim());
        }
    }

    private static String wireName(ConnectionService service) {
        return service.name().toLowerCase(Locale.ROOT);
    }
}
