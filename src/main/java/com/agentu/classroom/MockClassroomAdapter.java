package com.agentu.classroom;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.NoSuchElementException;
import java.util.UUID;

import com.agentu.common.sample.SampleIds;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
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
        return switch (externalMaterialId) {
            case "software-design-slides" -> openFixture("cohesion-and-coupling.pdf");
            case "sql-joins-handout" -> openFixture("sql-joins.docx");
            case "sample-material" -> new ByteArrayInputStream(
                    "Cohesion relates the responsibilities within a module.".getBytes(StandardCharsets.UTF_8));
            default -> throw new NoSuchElementException("Mock material content is unavailable");
        };
    }

    private InputStream openFixture(String fileName) {
        try {
            return new ClassPathResource("mock/materials/" + fileName).getInputStream();
        } catch (IOException exception) {
            throw new IllegalStateException("Mock material content is unavailable", exception);
        }
    }
}
