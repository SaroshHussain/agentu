package com.agentu.auth.persistence;

import java.util.Objects;

import com.agentu.common.persistence.PersistentEntity;
import com.agentu.common.persistence.UserAccount;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * Links a Google identity to an AgentU account.
 *
 * <p>The Google subject is the stable identity key. Email is stored for display only, because a
 * university can rename an address without creating a new person.</p>
 */
@Entity
@Table(name = "google_accounts", uniqueConstraints = @UniqueConstraint(columnNames = "subject"))
public class GoogleAccount extends PersistentEntity {

    @Column(nullable = false, unique = true, length = 320)
    private String subject;

    @Column(nullable = false)
    private String email;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private UserAccount user;

    protected GoogleAccount() {
    }

    public GoogleAccount(String subject, String email, UserAccount user) {
        this.subject = Objects.requireNonNull(subject, "subject");
        this.email = Objects.requireNonNull(email, "email");
        this.user = Objects.requireNonNull(user, "user");
    }

    public String getSubject() {
        return subject;
    }

    public String getEmail() {
        return email;
    }

    public UserAccount getUser() {
        return user;
    }
}
