package com.agentu.assignment;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import com.agentu.common.event.DeadlineSoonEvent;
import com.agentu.common.persistence.AssignmentStatus;
import com.agentu.common.persistence.UserAccount;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DeadlineReminders {

    private static final Duration WINDOW = Duration.ofHours(24);

    private final EntityManager database;
    private final Clock clock;

    public DeadlineReminders(EntityManager database, Clock clock) {
        this.database = database;
        this.clock = clock;
    }

    @Transactional
    public List<DeadlineSoonEvent> recordUpcoming(UUID userId) {
        // Use the same student lock as Classroom sync so status updates and reminder claims serialize.
        if (database.find(UserAccount.class, userId, LockModeType.PESSIMISTIC_WRITE) == null) {
            return List.of();
        }

        var now = clock.instant();
        var dueAssignments = database.createQuery("""
                select a.id from Assignment a
                where a.course.user.id = :user and a.status = :status
                    and a.dueAt > :now and a.dueAt <= :windowEnd
                    and not exists (
                        select r.assignmentId from DeadlineReminderRecord r where r.assignmentId = a.id
                    )
                order by a.dueAt, a.id
                """, UUID.class)
                .setParameter("user", userId)
                .setParameter("status", AssignmentStatus.PENDING)
                .setParameter("now", now)
                .setParameter("windowEnd", now.plus(WINDOW))
                .getResultList();

        for (UUID assignmentId : dueAssignments) {
            database.persist(new DeadlineReminderRecord(assignmentId));
        }
        return dueAssignments.stream().map(id -> new DeadlineSoonEvent(userId, id)).toList();
    }
}
