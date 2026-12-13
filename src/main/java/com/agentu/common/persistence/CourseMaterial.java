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
@Table(name = "course_materials", uniqueConstraints = @UniqueConstraint(columnNames = {"course_id", "external_id"}))
public class CourseMaterial extends PersistentEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "course_id", nullable = false)
    private Course course;

    @Column(name = "external_id", nullable = false)
    private String externalId;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false)
    private String fileName;

    @Column(nullable = false)
    private String contentType;

    private String lectureKey;

    protected CourseMaterial() {
    }

    public CourseMaterial(Course course, String externalId, String title, String fileName, String contentType) {
        this(course, externalId, title, fileName, contentType, null);
    }

    public CourseMaterial(Course course, String externalId, String title, String fileName, String contentType,
                          String lectureKey) {
        this.lectureKey = lectureKey;
        this.course = Objects.requireNonNull(course, "course");
        this.externalId = Objects.requireNonNull(externalId, "externalId");
        this.title = Objects.requireNonNull(title, "title");
        this.fileName = Objects.requireNonNull(fileName, "fileName");
        this.contentType = Objects.requireNonNull(contentType, "contentType");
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

    public String getFileName() {
        return fileName;
    }

    public String getLectureKey() {
        return lectureKey;
    }

    public String getContentType() {
        return contentType;
    }
}
