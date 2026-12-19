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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Function;

import com.agentu.assignment.AssignmentAttachment;
import com.agentu.common.persistence.AssignmentStatus;
import com.agentu.common.persistence.ConnectionService;
import com.agentu.google.GoogleWorkspaceApi;
import com.agentu.google.GoogleWorkspaceAccess;
import com.agentu.google.GoogleWorkspaceException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;

@Component
@Profile("google-oauth")
class GoogleClassroomAdapter implements ClassroomAdapter {
    private static final Logger log = LoggerFactory.getLogger(GoogleClassroomAdapter.class);
    private static final String COURSES = "https://classroom.googleapis.com/v1/courses";
    private static final String FILES = "https://www.googleapis.com/drive/v3/files";
    private static final ConnectionService CLASSROOM = ConnectionService.CLASSROOM;
    private static final String PDF = "application/pdf";
    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final Map<String, String> TYPES = Map.of(
            "pdf", PDF, "xlsx", XLSX, "txt", "text/plain", "md", "text/markdown", "csv", "text/csv",
            "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation");
    private static final Map<String, String> EXPORT_TYPES = Map.of(
            "application/vnd.google-apps.document", "text/plain",
            "application/vnd.google-apps.presentation", PDF,
            "application/vnd.google-apps.spreadsheet", XLSX);

    private final GoogleWorkspaceApi google;
    private final ExecutorService executor;

    GoogleClassroomAdapter(GoogleWorkspaceApi google,
            @Qualifier("classroomFetchExecutor") ExecutorService executor) {
        this.google = google;
        this.executor = executor;
    }

    @Override
    public Snapshot fetch(UUID userId) {
        var courses = new ArrayList<Course>();
        var assignments = new ArrayList<Assignment>();
        for (JsonNode course : google.list(userId, CLASSROOM, "courses",
                page(COURSES + "?courseStates=ACTIVE&studentId=me"))) {
            String name = course.path("name").asText();
            if (!ClassroomCourseFilter.excludes(name)) {
                courses.add(new Course(course.path("id").asText(), column(name)));
            }
        }

        var materials = new ArrayList<Material>();
        boolean readWork = google.hasScope(userId, GoogleWorkspaceAccess.CLASSROOM_WORK)
                || google.hasScope(userId, GoogleWorkspaceAccess.CLASSROOM_SUBMISSIONS);
        boolean readMaterials = google.hasScope(userId, GoogleWorkspaceAccess.CLASSROOM_MATERIALS);
        boolean readAnnouncements = google.hasScope(userId, GoogleWorkspaceAccess.CLASSROOM_ANNOUNCEMENTS);
        var fetches = new ArrayList<CompletableFuture<CourseData>>();
        try {
            for (Course course : courses) {
                fetches.add(CompletableFuture.supplyAsync(
                        () -> fetchCourse(userId, course, readWork, readMaterials, readAnnouncements), executor));
            }
            for (var fetch : fetches) {
                CourseData data = fetch.join();
                assignments.addAll(data.assignments());
                materials.addAll(data.materials());
            }
        } catch (CompletionException | RejectedExecutionException failure) {
            fetches.forEach(fetch -> fetch.cancel(true));
            if (failure.getCause() instanceof RuntimeException cause) {
                throw cause;
            }
            throw new GoogleWorkspaceException();
        }
        log.info("Classroom sync returned {} courses, {} assignments, and {} attachments",
                courses.size(), assignments.size(), materials.size());
        return new Snapshot(courses, assignments, materials);
    }

    private CourseData fetchCourse(UUID userId, Course course, boolean readWork,
            boolean readMaterials, boolean readAnnouncements) {
        String id = course.externalId();
        var assignments = new ArrayList<Assignment>();
        var courseMaterials = new LinkedHashMap<String, Material>();
        if (readWork) {
            Set<String> submitted = submittedWork(userId, id);
            for (JsonNode work : google.list(userId, CLASSROOM, "courseWork",
                    page(COURSES + "/{course}/courseWork?courseWorkStates=PUBLISHED", id))) {
                String workId = work.path("id").asText();
                collectAttachments(userId, id, "work:" + workId, work.path("title").asText(), work, courseMaterials);
                assignments.add(new Assignment(workId, id, column(work.path("title").asText()),
                        work.path("description").asText(""), null, deadline(work),
                        submitted.contains(workId) ? AssignmentStatus.SUBMITTED : AssignmentStatus.PENDING,
                        assignmentAttachments(work, courseMaterials), work.path("alternateLink").asText(null)));
            }
        }
        if (readMaterials) {
            for (JsonNode post : google.list(userId, CLASSROOM, "courseWorkMaterial",
                    page(COURSES + "/{course}/courseWorkMaterials?courseWorkMaterialStates=PUBLISHED", id))) {
                collectAttachments(userId, id, "material:" + post.path("id").asText(),
                        post.path("title").asText(), post, courseMaterials);
            }
        }
        if (readAnnouncements) {
            for (JsonNode post : google.list(userId, CLASSROOM, "announcements",
                    page(COURSES + "/{course}/announcements?announcementStates=PUBLISHED", id))) {
                String title = post.path("text").asText("").lines().filter(line -> !line.isBlank())
                        .findFirst().orElse("Class announcement");
                collectAttachments(userId, id, "announcement:" + post.path("id").asText(),
                        title, post, courseMaterials);
            }
        }
        return new CourseData(assignments, new ArrayList<>(courseMaterials.values()));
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

    private void collectAttachments(UUID user, String course, String lecture, String title,
                                    JsonNode post, Map<String, Material> materials) {
        for (JsonNode attachment : post.path("materials")) {
            JsonNode file = attachment.path("driveFile").path("driveFile");
            String id = file.path("id").asText("");
            if (id.isBlank() || materials.containsKey(id)) {
                continue;
            }
            String name = file.path("title").asText("");
            String type = TYPES.get(name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT));
            if (type == null && google.hasScope(user, GoogleWorkspaceAccess.DRIVE_READ)) {
                try {
                    String mime = driveMimeType(user, id);
                    type = EXPORT_TYPES.getOrDefault(mime, mime);
                } catch (GoogleWorkspaceAccess.PermissionRequired | GoogleWorkspaceException inaccessible) {
                    // An inaccessible attachment should not discard a student's coursework.
                }
            }
            materials.put(id, new Material(id, course, column(title.isBlank() ? name : title),
                    column(name.isBlank() ? "Class attachment" : name),
                    type == null || type.isBlank() ? "application/octet-stream" : type, lecture));
        }
    }

    private List<AssignmentAttachment> assignmentAttachments(JsonNode work, Map<String, Material> materials) {
        var attachments = new ArrayList<AssignmentAttachment>();
        for (JsonNode item : work.path("materials")) {
            JsonNode drive = item.path("driveFile").path("driveFile");
            String id = drive.path("id").asText("");
            Material material = materials.get(id);
            if (material != null) {
                String url = drive.path("alternateLink").asText("");
                if (url.isBlank()) {
                    url = UriComponentsBuilder.fromUriString("https://drive.google.com/open")
                            .queryParam("id", "{id}").encode().buildAndExpand(id).toUriString();
                }
                attachments.add(new AssignmentAttachment(material.fileName(), material.contentType(), url, id));
            } else {
                for (String kind : List.of("link", "youtubeVideo", "form")) {
                    JsonNode link = item.path(kind);
                    String url = link.path("url").asText(link.path("alternateLink").asText(""));
                    if (!url.isBlank()) {
                        attachments.add(new AssignmentAttachment(link.path("title").asText(kind), kind, url, null));
                        break;
                    }
                }
            }
        }
        return attachments;
    }

    private String driveMimeType(UUID user, String id) {
        URI uri = UriComponentsBuilder.fromUriString(FILES).pathSegment("{id}").queryParam("fields", "mimeType")
                .encode().buildAndExpand(id).toUri();
        return google.get(user, CLASSROOM, uri, GoogleWorkspaceAccess.DRIVE_READ).path("mimeType").asText("");
    }

    @Override
    public InputStream openMaterial(UUID userId, String externalMaterialId) {
        String export = EXPORT_TYPES.get(driveMimeType(userId, externalMaterialId));
        var builder = UriComponentsBuilder.fromUriString(FILES).pathSegment("{id}");
        URI uri = export == null
                ? builder.queryParam("alt", "media").encode().buildAndExpand(externalMaterialId).toUri()
                : builder.pathSegment("export").queryParam("mimeType", "{type}").encode()
                        .buildAndExpand(externalMaterialId, export).toUri();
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

    private record CourseData(List<Assignment> assignments, List<Material> materials) {
    }
}
