package com.agentu.job;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.agentu.common.sample.SampleIds;
import org.springframework.stereotype.Component;

@Component
class PlaceholderJobQuery implements JobQuery {

    private static final Listing SAMPLE = new Listing(
            SampleIds.JOB, "Java Intern", "Example Labs", "Remote", "Internship",
            "Coursework in software development", "Java, Git", "https://example.test/jobs/java-intern");

    @Override
    public List<Listing> list(UUID userId) {
        return SampleIds.USER.equals(userId) ? List.of(SAMPLE) : List.of();
    }

    @Override
    public Optional<Listing> findById(UUID userId, UUID id) {
        return list(userId).stream()
                .filter(item -> item.id().equals(id))
                .findFirst();
    }
}
