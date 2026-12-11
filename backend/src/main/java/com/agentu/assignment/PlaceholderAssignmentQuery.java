package com.agentu.assignment;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.agentu.common.persistence.AssignmentStatus;
import com.agentu.common.sample.SampleIds;
import org.springframework.stereotype.Component;

@Component
class PlaceholderAssignmentQuery implements AssignmentQuery {

    private static final Details SAMPLE = new Details(
            SampleIds.ASSIGNMENT, SampleIds.COURSE, "Design Patterns Exercise",
            "Explain the Observer pattern.", "Include a class diagram.",
            Instant.parse("2030-01-12T12:00:00Z"), AssignmentStatus.PENDING);

    @Override
    public List<Details> list(UUID userId) {
        return SampleIds.USER.equals(userId) ? List.of(SAMPLE) : List.of();
    }

    @Override
    public Optional<Details> findById(UUID userId, UUID id) {
        return list(userId).stream()
                .filter(item -> item.id().equals(id))
                .findFirst();
    }
}
