package com.agentu.auth;

import jakarta.validation.constraints.NotNull;

/** Wire models for {@code GET /api/settings} and {@code PUT /api/settings}. */
final class SettingsDtos {

    private SettingsDtos() {
    }

    /** Current switch state. Missing rows read as both switches off. */
    record View(boolean autoSyncEnabled, boolean deadlineRemindersEnabled) {
    }

    /**
     * Both switches are required so a PUT replaces the whole settings object instead of guessing
     * which field the client omitted. The boxed types let bean validation reject a missing field.
     */
    record UpdateRequest(
            @NotNull Boolean autoSyncEnabled,
            @NotNull Boolean deadlineRemindersEnabled
    ) {
    }

    static View view(SettingsQuery.Settings settings) {
        return new View(settings.autoSyncEnabled(), settings.deadlineRemindersEnabled());
    }
}
