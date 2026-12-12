package com.agentu.classroom;

import java.util.List;
import java.util.UUID;

import com.agentu.auth.CurrentUser;
import com.agentu.common.persistence.Course;
import com.agentu.common.persistence.CourseMaterial;
import jakarta.persistence.EntityManager;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
class ClassroomController {

    private final CurrentUser currentUser;
    private final ClassroomSyncService sync;
    private final EntityManager database;

    ClassroomController(CurrentUser currentUser, ClassroomSyncService sync, EntityManager database) {
        this.currentUser = currentUser;
        this.sync = sync;
        this.database = database;
    }

    @GetMapping("/courses")
    List<CourseView> courses() {
        return database.createQuery("""
                select c from Course c where c.user.id = :user order by c.title, c.id
                """, Course.class)
                .setParameter("user", userId())
                .getResultList().stream()
                .map(course -> new CourseView(course.getId(), course.getTitle()))
                .toList();
    }

    @GetMapping("/courses/{id}/materials")
    List<MaterialView> materials(@PathVariable UUID id) {
        UUID user = userId();
        Long count = database.createQuery("""
                select count(c) from Course c where c.id = :id and c.user.id = :user
                """, Long.class)
                .setParameter("id", id)
                .setParameter("user", user)
                .getSingleResult();
        if (count == 0) {
            throw new ClassroomApiException("Course");
        }

        return database.createQuery("""
                select m from CourseMaterial m where m.course.id = :course and m.course.user.id = :user
                order by m.title, m.id
                """, CourseMaterial.class)
                .setParameter("course", id)
                .setParameter("user", user)
                .getResultList().stream()
                .map(material -> new MaterialView(material.getId(), id, material.getTitle(),
                        material.getFileName(), material.getContentType()))
                .toList();
    }

    @PostMapping("/sync")
    ClassroomSyncService.Result synchronize() {
        return sync.sync(userId());
    }

    private UUID userId() {
        return currentUser.current().orElseThrow(() -> new ClassroomApiException("Student account")).id();
    }

    record CourseView(UUID id, String title) {
    }

    record MaterialView(UUID id, UUID courseId, String title, String fileName, String contentType) {
    }
}
