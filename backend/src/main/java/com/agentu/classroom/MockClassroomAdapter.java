package com.agentu.classroom;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;

import com.agentu.common.persistence.AssignmentStatus;
import com.agentu.common.sample.SampleIds;
import org.springframework.stereotype.Component;

@Component
class MockClassroomAdapter implements ClassroomAdapter {

    private static final String COURSE_ID = "sample-course";
    private static final String MATERIAL_ID = "sample-material";

    @Override
    public Snapshot fetch(UUID userId) {
        if (!SampleIds.USER.equals(userId)) {
            return new Snapshot(List.of(), List.of(), List.of());
        }

        return new Snapshot(
                List.of(new Course(COURSE_ID, "Software Construction and Development")),
                List.of(new Assignment("sample-assignment", COURSE_ID, "Design Patterns Exercise",
                        "Explain the Observer pattern.", "Include a class diagram.",
                        Instant.parse("2030-01-12T12:00:00Z"), AssignmentStatus.PENDING)),
                List.of(new Material(MATERIAL_ID, COURSE_ID, "Software Design",
                        "software-design.txt", "text/plain")));
    }

    @Override
    public InputStream openMaterial(UUID userId, String externalMaterialId) {
        if (!SampleIds.USER.equals(userId) || !MATERIAL_ID.equals(externalMaterialId)) {
            throw new NoSuchElementException("Sample classroom material not found");
        }

        return new ByteArrayInputStream(
                "Cohesion relates the responsibilities within a module.".getBytes(StandardCharsets.UTF_8));
    }
}
