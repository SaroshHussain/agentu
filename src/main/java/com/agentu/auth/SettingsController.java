package com.agentu.auth;

import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Z3 routes for the two Profile and Settings switches.
 *
 * <p>The scheduled Classroom sync reads the same stored values through {@link SettingsQuery}, so
 * turning a switch off here stops the corresponding background work on the next run.</p>
 */
@RestController
@RequestMapping("/api/settings")
class SettingsController {

    private final CurrentUser currentUser;
    private final SettingsService settings;

    SettingsController(CurrentUser currentUser, SettingsService settings) {
        this.currentUser = currentUser;
        this.settings = settings;
    }

    /**
     * Returns the two switches.
     *
     * @return both values, defaulting to off before the first save
     */
    @GetMapping
    public SettingsDtos.View get() {
        return settings.get(currentUserId());
    }

    /**
     * Replaces both switches.
     *
     * @param request both values; a missing field is rejected with {@code VALIDATION_FAILED}
     * @return the stored values
     */
    @PutMapping
    public SettingsDtos.View update(@Valid @RequestBody SettingsDtos.UpdateRequest request) {
        return settings.update(currentUserId(), request);
    }

    private UUID currentUserId() {
        return currentUser.current()
                .orElseThrow(() -> new InvalidSessionException("No user is signed in"))
                .id();
    }
}
