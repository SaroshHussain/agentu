package com.agentu.common.persistence;

import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "courses", uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "external_id"}))
public class Course extends PersistentEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private UserAccount user;

    @Column(name = "external_id", nullable = false)
    private String externalId;

    @Column(nullable = false)
    private String title;

    private Boolean active;

    protected Course() {
    }

    public Course(UserAccount user, String externalId, String title) {
        this.user = Objects.requireNonNull(user, "user");
        this.externalId = Objects.requireNonNull(externalId, "externalId");
        this.title = Objects.requireNonNull(title, "title");
        this.active = true;
    }

    public boolean isActive() {
        return !Boolean.FALSE.equals(active);
    }

    public UserAccount getUser() {
        return user;
    }

    public String getExternalId() {
        return externalId;
    }

    public String getTitle() {
        return title;
    }
}
