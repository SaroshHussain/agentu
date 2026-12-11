package com.agentu.notes;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.agentu.common.sample.SampleIds;
import org.springframework.stereotype.Component;

@Component
class PlaceholderNotesQuery implements NotesQuery {

    private static final Details SAMPLE = new Details(
            SampleIds.NOTES, SampleIds.COURSE, SampleIds.MATERIAL, "Software Design",
            "Cohesion measures how closely a module's responsibilities are related.",
            Instant.parse("2026-12-11T09:00:00Z"));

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
