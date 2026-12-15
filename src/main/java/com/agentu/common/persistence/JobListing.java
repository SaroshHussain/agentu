package com.agentu.common.persistence;

import java.time.Instant;
import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "job_listings", uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "source_message_id"}))
public class JobListing extends PersistentEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private UserAccount user;

    @Column(name = "source_message_id", nullable = false)
    private String sourceMessageId;

    @Enumerated(EnumType.STRING)
    @Column(name = "message_source", length = 32)
    private JobMessageSource messageSource;

    @Column(nullable = false)
    private String role;

    @Column(nullable = false)
    private String company;

    private String location;

    private String employmentType;

    @Lob
    private String requirements;

    @Lob
    private String skills;

    @Column(length = 2048)
    private String applyUrl;

    @Column(nullable = false)
    private Instant receivedAt;

    /** The email the listing was extracted from, shown when the student taps "View original email". */
    @Lob
    private String originalEmail;

    protected JobListing() {
    }

    public JobListing(
            UserAccount user,
            String sourceMessageId,
            String role,
            String company,
            String location,
            String employmentType,
            String requirements,
            String skills,
            String applyUrl,
            Instant receivedAt,
            String originalEmail
    ) {
        this.user = Objects.requireNonNull(user, "user");
        this.sourceMessageId = Objects.requireNonNull(sourceMessageId, "sourceMessageId");
        this.role = Objects.requireNonNull(role, "role");
        this.company = Objects.requireNonNull(company, "company");
        this.location = location;
        this.employmentType = employmentType;
        this.requirements = requirements;
        this.skills = skills;
        this.applyUrl = applyUrl;
        this.receivedAt = Objects.requireNonNull(receivedAt, "receivedAt");
        this.originalEmail = originalEmail;
    }

    public UserAccount getUser() {
        return user;
    }

    public String getSourceMessageId() {
        return sourceMessageId;
    }

    public void setMessageSource(JobMessageSource messageSource) {
        this.messageSource = Objects.requireNonNull(messageSource, "messageSource");
    }

    public String getRole() {
        return role;
    }

    public String getCompany() {
        return company;
    }

    public String getLocation() {
        return location;
    }

    public String getEmploymentType() {
        return employmentType;
    }

    public String getRequirements() {
        return requirements;
    }

    public String getSkills() {
        return skills;
    }

    public String getApplyUrl() {
        return applyUrl;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public String getOriginalEmail() {
        return originalEmail;
    }
}
