package com.agentu.auth;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface CurrentUser {

    Optional<Profile> current();

    record Profile(UUID id, String email, String displayName, Instant classroomSyncedAt) {
        public Profile(UUID id, String email, String displayName) {
            this(id, email, displayName, null);
        }
    }
}
