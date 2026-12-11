package com.agentu.auth;

import java.util.UUID;

public interface SettingsQuery {

    Settings get(UUID userId);

    record Settings(boolean autoSyncEnabled, boolean deadlineRemindersEnabled) {
    }
}
