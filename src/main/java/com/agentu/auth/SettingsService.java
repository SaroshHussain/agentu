package com.agentu.auth;

import java.util.Objects;
import java.util.UUID;

import com.agentu.auth.persistence.UserSettingsRepository;
import com.agentu.common.persistence.UserAccount;
import com.agentu.common.persistence.UserSettings;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads and replaces the two Profile and Settings switches.
 *
 * <p>The user row is locked while settings are replaced, so two fast taps cannot create two rows
 * for the same student; the unique constraint on {@code user_settings.user_id} is the database
 * backstop.</p>
 */
@Service
class SettingsService {

    private static final Logger log = LoggerFactory.getLogger(SettingsService.class);

    private final SettingsQuery query;
    private final UserSettingsRepository settings;
    private final EntityManager database;

    SettingsService(SettingsQuery query, UserSettingsRepository settings, EntityManager database) {
        this.query = query;
        this.settings = settings;
        this.database = database;
    }

    /**
     * Returns the signed-in student's switches.
     *
     * @param userId signed-in student
     * @return the stored settings, or both switches off when the student has never saved them
     */
    SettingsDtos.View get(UUID userId) {
        return SettingsDtos.view(query.get(userId));
    }

    /**
     * Replaces both switches and returns the stored state.
     *
     * @param userId signed-in student
     * @param request both switch values
     * @return the stored settings
     * @throws ApiValidationException when a switch is missing
     * @throws InvalidSessionException when the signed-in account no longer exists
     */
    @Transactional
    SettingsDtos.View update(UUID userId, SettingsDtos.UpdateRequest request) {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(request, "request");
        if (request.autoSyncEnabled() == null || request.deadlineRemindersEnabled() == null) {
            throw new ApiValidationException("Both autoSyncEnabled and deadlineRemindersEnabled are required");
        }

        UserAccount user = database.find(UserAccount.class, userId, LockModeType.PESSIMISTIC_WRITE);
        if (user == null) {
            throw new InvalidSessionException("The signed-in account no longer exists");
        }

        UserSettings row = settings.findByUser_Id(userId)
                .orElseGet(() -> settings.save(new UserSettings(user, false, false)));
        row.update(request.autoSyncEnabled(), request.deadlineRemindersEnabled());
        log.info("Updated settings for user {}: autoSync={}, deadlineReminders={}",
                userId, row.isAutoSyncEnabled(), row.isDeadlineRemindersEnabled());
        return SettingsDtos.view(new SettingsQuery.Settings(
                row.isAutoSyncEnabled(), row.isDeadlineRemindersEnabled()));
    }
}
