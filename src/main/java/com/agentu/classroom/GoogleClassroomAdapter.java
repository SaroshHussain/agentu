package com.agentu.classroom;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import com.agentu.common.persistence.AssignmentStatus;
import com.agentu.common.persistence.ConnectionService;
import com.agentu.google.GoogleWorkspaceApi;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;

@Component
@Profile("google-oauth")
class GoogleClassroomAdapter implements ClassroomAdapter {
    private static final String COURSES = "https://classroom.googleapis.com/v1/courses";
    private static final String FILES = "https://www.googleapis.com/drive/v3/files";
    private static final ConnectionService CLASSROOM = ConnectionService.CLASSROOM;
    private static final Map<String, String> TYPES = Map.of(
            "pdf", "application/pdf",
            "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation");

    private final GoogleWorkspaceApi google;

    GoogleClassroomAdapter(GoogleWorkspaceApi google) {
        this.google = google;
    }

    @Override
    public Snapshot fetch(UUID userId) {
        var courses = new ArrayList<Course>();
        var assignments = new ArrayList<Assignment>();
        for (JsonNode course : google.list(userId, CLASSROOM, "courses",
                page(COURSES + "?courseStates=ACTIVE&studentId=me"))) {
            courses.add(new Course(course.path("id").asText(), column(course.path("name").asText())));
        }

        var materials = new ArrayList<Material>();
        for (Course course : courses) {
            String id = course.externalId();
            Set<String> submitted = submittedWork(userId, id);
            var courseMaterials = new LinkedHashMap<String, Material>();
            for (JsonNode work : google.list(userId, CLASSROOM, "courseWork",
                    page(COURSES + "/{course}/courseWork?courseWorkStates=PUBLISHED", id))) {
                String workId = work.path("id").asText();
                assignments.add(new Assignment(workId, id, column(work.path("title").asText()),
                        work.path("description").asText(""), null, deadline(work),
                        submitted.contains(workId) ? AssignmentStatus.SUBMITTED : AssignmentStatus.PENDING));
                collectAttachments(id, work, courseMaterials);
            }
            for (JsonNode post : google.list(userId, CLASSROOM, "courseWorkMaterial",
                    page(COURSES + "/{course}/courseWorkMaterials?courseWorkMaterialStates=PUBLISHED", id))) {
                collectAttachments(id, post, courseMaterials);
            }
            materials.addAll(courseMaterials.values());
        }
        return new Snapshot(courses, assignments, materials);
    }

    private Set<String> submittedWork(UUID userId, String course) {
        var submitted = new HashSet<String>();
        for (JsonNode submission : google.list(userId, CLASSROOM, "studentSubmissions",
                page(COURSES + "/{course}/courseWork/-/studentSubmissions?userId=me", course))) {
            String state = submission.path("state").asText();
            if ("TURNED_IN".equals(state) || "RETURNED".equals(state)) {
                submitted.add(submission.path("courseWorkId").asText());
            }
        }
        return submitted;
    }

    private static void collectAttachments(String course, JsonNode post, Map<String, Material> materials) {
        for (JsonNode attachment : post.path("materials")) {
            JsonNode file = attachment.path("driveFile").path("driveFile");
            String id = file.path("id").asText("");
            String name = file.path("title").asText("");
            String type = TYPES.get(name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT));
            if (!id.isBlank() && type != null) {
                materials.putIfAbsent(id, new Material(id, course, column(post.path("title").asText()),
                        column(name), type));
            }
        }
    }

    @Override
    public InputStream openMaterial(UUID userId, String externalMaterialId) {
        URI uri = UriComponentsBuilder.fromUriString(FILES).pathSegment("{id}").queryParam("alt", "media")
                .encode().buildAndExpand(externalMaterialId).toUri();
        return new ByteArrayInputStream(google.downloadClassroomMaterial(userId, uri));
    }

    private static Function<String, URI> page(String url, Object... path) {
        return token -> {
            var builder = UriComponentsBuilder.fromUriString(url).queryParam("pageSize", 100);
            if (token.isEmpty()) {
                return builder.encode().buildAndExpand(path).toUri();
            }
            var variables = java.util.Arrays.copyOf(path, path.length + 1);
            variables[path.length] = token;
            return builder.queryParam("pageToken", "{token}").encode().buildAndExpand(variables).toUri();
        };
    }

    private static Instant deadline(JsonNode work) {
        JsonNode date = work.path("dueDate");
        if (date.isMissingNode() || date.isNull()) {
            return null;
        }
        JsonNode time = work.path("dueTime");
        var day = LocalDate.of(date.path("year").asInt(), date.path("month").asInt(), date.path("day").asInt());
        var clock = LocalTime.of(time.path("hours").asInt(), time.path("minutes").asInt(),
                time.path("seconds").asInt(), time.path("nanos").asInt());
        return day.atTime(clock).toInstant(ZoneOffset.UTC);
    }

    private static String column(String value) {
        return value.substring(0, value.offsetByCodePoints(0, Math.min(255, value.codePointCount(0, value.length()))));
    }
}
