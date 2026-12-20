package com.agentu.classroom;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.agentu.common.event.NewAssignmentEvent;
import com.agentu.common.event.NewMaterialEvent;
import com.agentu.common.persistence.Assignment;
import com.agentu.common.persistence.Course;
import com.agentu.common.persistence.CourseMaterial;
import com.agentu.common.persistence.UserAccount;
import com.agentu.dashboard.ClassroomDashboardCache;
import com.agentu.notes.AutomaticNotes;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.ObjectMapper;

@Service
class ClassroomSyncService {

    private final ClassroomAdapter adapter;
    private final EntityManager database;
    private final ApplicationEventPublisher publisher;
    private final Clock clock;
    private final ObjectMapper json;
    private final AutomaticNotes automaticNotes;

    ClassroomSyncService(ClassroomAdapter adapter, EntityManager database, ApplicationEventPublisher publisher,
            Clock clock, ObjectMapper json, AutomaticNotes automaticNotes) {
        this.adapter = adapter;
        this.database = database;
        this.publisher = publisher;
        this.clock = clock;
        this.json = json;
        this.automaticNotes = automaticNotes;
    }

    @Transactional
    public Result sync(UUID userId) {
        return sync(userId, true);
    }

    @Transactional
    public void syncIfStale(UUID userId) {
        sync(userId, false);
    }

    private Result sync(UUID userId, boolean force) {
        // Check freshness under the same lock used by explicit refreshes.
        UserAccount user = database.find(UserAccount.class, userId, LockModeType.PESSIMISTIC_WRITE);
        if (user == null) {
            throw new ClassroomApiException("Student account");
        }

        Instant lastSync = user.getClassroomSyncedAt();
        if (!force && lastSync != null && lastSync.plus(ClassroomDashboardCache.FRESHNESS).isAfter(clock.instant())) {
            return null;
        }

        var snapshot = adapter.fetch(userId);
        var courses = new HashMap<String, Course>();
        // Keep historical notes and material records while hiding inactive courses from Assignments.
        database.createQuery("update Course c set c.active = false where c.user.id = :user")
                .setParameter("user", userId)
                .executeUpdate();
        for (var source : snapshot.courses()) {
            courses.put(source.externalId(), saveCourse(user, source));
        }

        var events = new ArrayList<Object>();
        int newAssignments = 0;
        for (var source : snapshot.assignments()) {
            var course = requireCourse(courses, source.courseExternalId());
            var created = saveAssignment(course, source);
            if (created != null) {
                events.add(new NewAssignmentEvent(userId, created));
                newAssignments++;
            }
        }

        int newMaterials = 0;
        for (var source : snapshot.materials()) {
            var course = requireCourse(courses, source.courseExternalId());
            var created = saveMaterial(course, source);
            if (created != null) {
                events.add(new NewMaterialEvent(userId, created));
                newMaterials++;
            }
        }

        user.markClassroomSynced(clock.instant());
        if (!events.isEmpty()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    events.forEach(publisher::publishEvent);
                }
            });
        }
        return new Result(courses.size(), newAssignments, newMaterials);
    }

    private Course saveCourse(UserAccount user, ClassroomAdapter.Course source) {
        var existing = database.createQuery("""
                select c from Course c where c.user.id = :user and c.externalId = :externalId
                """, Course.class)
                .setParameter("user", user.getId())
                .setParameter("externalId", source.externalId())
                .getSingleResultOrNull();
        if (existing == null) {
            var course = new Course(user, source.externalId(), source.title());
            database.persist(course);
            return course;
        }

        database.createQuery("update Course set title = :title, active = true where id = :id")
                .setParameter("title", source.title())
                .setParameter("id", existing.getId())
                .executeUpdate();
        return existing;
    }

    private UUID saveAssignment(Course course, ClassroomAdapter.Assignment source) {
        String attachments = json.writeValueAsString(source.attachments());
        int matched = database.createQuery("""
                update Assignment a set a.title = :title, a.instructions = :instructions,
                    a.attachmentText = :attachment, a.dueAt = :dueAt, a.status = :status,
                    a.attachmentsJson = :attachments, a.classroomUrl = :classroomUrl
                where a.course.id = :course and a.externalId = :externalId
                """)
                .setParameter("title", source.title())
                .setParameter("instructions", source.instructions())
                .setParameter("attachment", source.attachmentText())
                .setParameter("attachments", attachments)
                .setParameter("classroomUrl", source.classroomUrl())
                .setParameter("dueAt", source.dueAt())
                .setParameter("status", source.status())
                .setParameter("course", course.getId())
                .setParameter("externalId", source.externalId())
                .executeUpdate();
        if (matched != 0) {
            return null;
        }
        var assignment = new Assignment(course, source.externalId(), source.title(), source.instructions(),
                source.attachmentText(), source.dueAt(), source.status());
        assignment.setSourceDetails(attachments, source.classroomUrl());
        database.persist(assignment);
        return assignment.getId();
    }

    private UUID saveMaterial(Course course, ClassroomAdapter.Material source) {
        int matched = database.createQuery("""
                update CourseMaterial m set m.title = :title, m.fileName = :fileName, m.contentType = :contentType,
                    m.lectureKey = :lectureKey
                where m.course.id = :course and m.externalId = :externalId
                """)
                .setParameter("title", source.title())
                .setParameter("fileName", source.fileName())
                .setParameter("contentType", source.contentType())
                .setParameter("lectureKey", source.lectureKey())
                .setParameter("course", course.getId())
                .setParameter("externalId", source.externalId())
                .executeUpdate();
        if (matched != 0) {
            return null;
        }
        var material = new CourseMaterial(course, source.externalId(), source.title(),
                source.fileName(), source.contentType(), source.lectureKey());
        database.persist(material);
        automaticNotes.enqueue(material);
        return material.getId();
    }

    private Course requireCourse(Map<String, Course> courses, String externalId) {
        var course = courses.get(externalId);
        if (course == null) {
            throw new IllegalStateException("Classroom record references an unknown course: " + externalId);
        }
        return course;
    }

    record Result(int courses, int newAssignments, int newMaterials) {
    }
}
