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
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "lecture_notes", uniqueConstraints = @UniqueConstraint(columnNames = {"material_id"}))
public class LectureNotes extends PersistentEntity {

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "material_id", nullable = false)
    private CourseMaterial material;

    @Lob
    @Column(nullable = false)
    private String content;

    @Column(nullable = false)
    private Instant createdAt;

    private String driveFileId;

    @Enumerated(EnumType.STRING)
    private DriveStatus driveStatus;

    protected LectureNotes() {
    }

    public LectureNotes(CourseMaterial material, String content, Instant createdAt) {
        this.material = Objects.requireNonNull(material, "material");
        this.content = Objects.requireNonNull(content, "content");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    }

    public CourseMaterial getMaterial() {
        return material;
    }

    public String getContent() {
        return content;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public String getDriveFileId() {
        return driveFileId;
    }

    public DriveStatus getDriveStatus() {
        return driveStatus == null ? DriveStatus.LOCAL : driveStatus;
    }

    public void markDriveSaved(String fileId) {
        driveFileId = Objects.requireNonNull(fileId, "fileId");
        driveStatus = DriveStatus.SAVED;
    }

    public void markDriveFailed() {
        driveStatus = DriveStatus.FAILED;
    }

    public enum DriveStatus {
        LOCAL, FAILED, SAVED
    }
}
