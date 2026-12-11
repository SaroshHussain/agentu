package com.agentu.auth;

import java.util.UUID;

import com.agentu.common.sample.SampleIds;
import org.springframework.stereotype.Component;

@Component
class PlaceholderSettingsQuery implements SettingsQuery {

    @Override
    public Settings get(UUID userId) {
        boolean sampleUser = SampleIds.USER.equals(userId);
        return new Settings(sampleUser, sampleUser);
    }
}
