package com.agentu.ai;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.agentu.common.persistence.AiTask;
import com.agentu.common.persistence.TaskStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

interface AiTaskRepository extends JpaRepository<AiTask, UUID> {

    Optional<AiTask> findByIdAndOwnerId(UUID id, UUID ownerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<AiTask> findFirstByStatusOrderByCreatedAtAscIdAsc(TaskStatus status);

    List<AiTask> findAllByStatus(TaskStatus status);
}
