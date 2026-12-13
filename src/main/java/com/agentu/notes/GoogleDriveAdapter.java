package com.agentu.notes;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

import com.agentu.common.persistence.ConnectionService;
import com.agentu.google.GoogleWorkspaceApi;
import com.agentu.google.GoogleWorkspaceException;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.ObjectMapper;

@Component
@Profile("google-oauth")
class GoogleDriveAdapter implements DriveAdapter {
    private static final String FILES = "https://www.googleapis.com/drive/v3/files";
    private static final URI UPLOAD = URI.create(
            "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id");

    private final GoogleWorkspaceApi google;
    private final ObjectMapper json;

    GoogleDriveAdapter(GoogleWorkspaceApi google, ObjectMapper json) {
        this.google = google;
        this.json = json;
    }

    @Override
    public String saveNotes(UUID userId, UUID notesId, String title, String content) {
        String query = "trashed = false and appProperties has { key='agentuNoteId' and value='" + notesId + "' }";
        URI list = UriComponentsBuilder.fromUriString(FILES).queryParam("q", "{query}")
                .queryParam("fields", "files(id),nextPageToken").encode().buildAndExpand(query).toUri();
        var matches = google.get(userId, ConnectionService.DRIVE, list).path("files");
        if (!matches.isEmpty()) {
            return matches.get(0).path("id").asText();
        }

        String metadata = json.writeValueAsString(Map.of("name", title + ".txt", "mimeType", "text/plain",
                "appProperties", Map.of("agentuNoteId", notesId.toString())));
        String boundary = UUID.randomUUID().toString();
        String multipart = "--" + boundary + "\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n"
                + metadata + "\r\n--" + boundary + "\r\nContent-Type: text/plain; charset=UTF-8\r\n\r\n"
                + content + "\r\n--" + boundary + "--\r\n";
        String id = google.upload(userId, UPLOAD, new MediaType("multipart", "related", Map.of("boundary", boundary)),
                multipart.getBytes(StandardCharsets.UTF_8)).path("id").asText("");
        if (id.isBlank()) {
            throw new GoogleWorkspaceException();
        }
        return id;
    }
}
