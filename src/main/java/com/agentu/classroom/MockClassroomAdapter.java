package com.agentu.classroom;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.NoSuchElementException;
import java.util.UUID;

import com.agentu.common.sample.SampleIds;
import org.springframework.core.io.ClassPathResource;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@Profile("!google-oauth")
class MockClassroomAdapter implements ClassroomAdapter {

    private final Snapshot fixture;

    MockClassroomAdapter(ObjectMapper mapper) throws IOException {
        try (var source = new ClassPathResource("mock/classroom.json").getInputStream()) {
            fixture = mapper.readValue(source, Snapshot.class);
        }
    }

    @Override
    public Snapshot fetch(UUID userId) {
        if (!SampleIds.USER.equals(userId)) {
            return fixture;
        }

        // The M1 sample profile still represents the original single-course demo.
        return new Snapshot(
                fixture.courses().stream().filter(course -> course.externalId().equals("sample-course")).toList(),
                fixture.assignments().stream().filter(item -> item.externalId().equals("sample-assignment")).toList(),
                fixture.materials().stream().filter(item -> item.externalId().equals("sample-material")).toList());
    }

    @Override
    public InputStream openMaterial(UUID userId, String externalMaterialId) {
        var material = fetch(userId).materials().stream()
                .filter(item -> item.externalId().equals(externalMaterialId))
                .findFirst()
                .orElseThrow(() -> new NoSuchElementException("Mock material content is unavailable"));
        if ("sample-material".equals(externalMaterialId)) {
            return new ByteArrayInputStream(
                    "Cohesion relates the responsibilities within a module.".getBytes(StandardCharsets.UTF_8));
        }
        try {
            return new ClassPathResource("mock/materials/" + material.fileName()).getInputStream();
        } catch (IOException exception) {
            throw new UncheckedIOException("Mock material content could not be opened", exception);
        }
    }
}
