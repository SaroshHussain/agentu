package com.agentu.job;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JobQuery {

    List<Listing> list(UUID userId);

    Optional<Listing> findById(UUID userId, UUID jobId);

    record Listing(UUID id, String role, String company, String location, String employmentType,
                   String requirements, String skills, String applyUrl) {
    }
}
