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
@Table(name = "assignments", uniqueConstraints = @UniqueConstraint(columnNames = {"course_id", "external_id"}))
public class Assignment extends PersistentEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "course_id", nullable = false)
    private Course course;

    @Column(name = "external_id", nullable = false)
    private String externalId;

    @Column(nullable = false)
    private String title;

    @Lob
    @Column(nullable = false)
    private String instructions;

    @Lob
    private String attachmentText;

    @Lob
    private String attachmentsJson;

    @Column(length = 2048)
    private String classroomUrl;

    private Instant dueAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private AssignmentStatus status;

    protected Assignment() {
    }

    public Assignment(
            Course course,
            String externalId,
            String title,
            String instructions,
            String attachmentText,
            Instant dueAt,
            AssignmentStatus status
    ) {
        this.course = Objects.requireNonNull(course, "course");
        this.externalId = Objects.requireNonNull(externalId, "externalId");
        this.title = Objects.requireNonNull(title, "title");
        this.instructions = Objects.requireNonNull(instructions, "instructions");
        this.attachmentText = attachmentText;
        this.dueAt = dueAt;
        this.status = Objects.requireNonNull(status, "status");
    }

    public void setSourceDetails(String attachmentsJson, String classroomUrl) {
        this.attachmentsJson = attachmentsJson;
        this.classroomUrl = classroomUrl;
    }

    public String getAttachmentsJson() {
        return attachmentsJson;
    }

    public String getClassroomUrl() {
        return classroomUrl;
    }

    public Course getCourse() {
        return course;
    }

    public String getExternalId() {
        return externalId;
    }

    public String getTitle() {
        return title;
    }

    public String getInstructions() {
        return instructions;
    }

    public String getAttachmentText() {
        return attachmentText;
    }

    public Instant getDueAt() {
        return dueAt;
    }

    public AssignmentStatus getStatus() {
        return status;
    }
}
