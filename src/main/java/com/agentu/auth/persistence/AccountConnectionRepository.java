package com.agentu.auth.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.agentu.common.persistence.AccountConnection;
import com.agentu.common.persistence.ConnectionService;
import org.springframework.data.jpa.repository.JpaRepository;

/** Read and write access to the per-user Classroom, Gmail and Drive connection flags. */
public interface AccountConnectionRepository extends JpaRepository<AccountConnection, UUID> {

    List<AccountConnection> findByUser_Id(UUID userId);

    Optional<AccountConnection> findByUser_IdAndService(UUID userId, ConnectionService service);

    long deleteByUser_IdAndService(UUID userId, ConnectionService service);
}
