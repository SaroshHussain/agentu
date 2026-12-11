package com.agentu.auth;

import java.util.Optional;
import java.util.UUID;

public interface CurrentUser {

    Optional<Profile> current();

    record Profile(UUID id, String email, String displayName) {
    }
}
