package com.agentu.notification;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.agentu.common.persistence.Notification;
import com.agentu.common.persistence.NotificationType;
import org.springframework.data.jpa.repository.JpaRepository;

/** Persistence for the bell-list rows created from the five Z3 events. */
interface NotificationRepository extends JpaRepository<Notification, UUID> {

    List<Notification> findByUser_IdOrderByCreatedAtDescIdDesc(UUID userId);

    Optional<Notification> findByIdAndUser_Id(UUID id, UUID userId);

    boolean existsByUser_IdAndTypeAndSubjectId(UUID userId, NotificationType type, UUID subjectId);
}
