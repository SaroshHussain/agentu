package com.agentu.auth;

import java.util.Optional;

import com.agentu.common.sample.SampleIds;
import org.springframework.stereotype.Component;

@Component
class PlaceholderCurrentUser implements CurrentUser {

    @Override
    public Optional<Profile> current() {
        return Optional.of(new Profile(SampleIds.USER, "student@example.test", "Sample Student"));
    }
}
