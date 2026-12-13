package com.agentu.auth;

import java.util.Objects;
import java.util.UUID;

import com.agentu.auth.persistence.UserSettingsRepository;
import com.agentu.common.persistence.UserSettings;
import com.agentu.common.sample.SampleIds;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Database-backed {@link SettingsQuery}.
 *
 * <p>A student who never opened Profile and Settings has no row yet and is opted out: the scheduled
 * sync and the reminder do not run until the student turns them on. The M1 sample profile keeps its
 * old "everything on" behaviour because it has no persisted account.</p>
 */
@Component
class DatabaseSettingsQuery implements SettingsQuery {

    private final UserSettingsRepository settings;

    DatabaseSettingsQuery(UserSettingsRepository settings) {
        this.settings = settings;
    }

    @Override
    @Transactional(readOnly = true)
    public Settings get(UUID userId) {
        Objects.requireNonNull(userId, "userId");
        if (SampleIds.USER.equals(userId)) {
            return new Settings(true, true);
        }
        return settings.findByUser_Id(userId)
                .map(DatabaseSettingsQuery::settings)
                .orElseGet(() -> new Settings(false, false));
    }

    private static Settings settings(UserSettings row) {
        return new Settings(row.isAutoSyncEnabled(), row.isDeadlineRemindersEnabled());
    }
}
