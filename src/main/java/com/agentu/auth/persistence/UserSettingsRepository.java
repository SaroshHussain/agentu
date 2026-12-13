package com.agentu.auth.persistence;

import java.util.Optional;
import java.util.UUID;

import com.agentu.common.persistence.UserSettings;
import org.springframework.data.jpa.repository.JpaRepository;

/** Read and write access to the two Profile and Settings switches. */
public interface UserSettingsRepository extends JpaRepository<UserSettings, UUID> {

    Optional<UserSettings> findByUser_Id(UUID userId);
}
