package com.agentu.common.persistence;

import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "account_connections", uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "service"}))
public class AccountConnection extends PersistentEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private UserAccount user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ConnectionService service;

    @Column(nullable = false)
    private boolean connected;

    protected AccountConnection() {
    }

    public AccountConnection(UserAccount user, ConnectionService service, boolean connected) {
        this.user = Objects.requireNonNull(user, "user");
        this.service = Objects.requireNonNull(service, "service");
        this.connected = connected;
    }

    public UserAccount getUser() {
        return user;
    }

    public ConnectionService getService() {
        return service;
    }

    public boolean isConnected() {
        return connected;
    }
}
