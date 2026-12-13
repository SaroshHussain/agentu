package com.agentu.notes;

import java.io.ByteArrayOutputStream;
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
    private static final String UPLOAD_FILES = "https://www.googleapis.com/upload/drive/v3/files";
    private static final URI UPLOAD = URI.create(UPLOAD_FILES + "?uploadType=multipart&fields=id");

    private final GoogleWorkspaceApi google;
    private final ObjectMapper json;
    private final NotesPdfRenderer pdf;

    GoogleDriveAdapter(GoogleWorkspaceApi google, ObjectMapper json, NotesPdfRenderer pdf) {
        this.google = google;
        this.json = json;
        this.pdf = pdf;
    }

    @Override
    public String saveNotes(UUID userId, UUID notesId, String title, String content) {
        String query = "trashed = false and appProperties has { key='agentuNoteId' and value='" + notesId + "' }";
        URI list = UriComponentsBuilder.fromUriString(FILES).queryParam("q", "{query}")
                .queryParam("fields", "files(id,mimeType)").encode().buildAndExpand(query).toUri();
        String legacyFileId = null;
        for (var match : google.get(userId, ConnectionService.DRIVE, list).path("files")) {
            String fileId = match.path("id").asText("");
            if (!fileId.isBlank()) {
                String mimeType = match.path("mimeType").asText("");
                if (MediaType.APPLICATION_PDF_VALUE.equals(mimeType)) {
                    return fileId;
                }
                if (MediaType.TEXT_PLAIN_VALUE.equals(mimeType)) {
                    legacyFileId = fileId;
                }
            }
        }

        String name = title.endsWith(".pdf") ? title : title + ".pdf";
        String metadata = json.writeValueAsString(Map.of("name", name, "mimeType", MediaType.APPLICATION_PDF_VALUE,
                "appProperties", Map.of("agentuNoteId", notesId.toString())));
        String boundary = UUID.randomUUID().toString();
        byte[] body = multipart(boundary, metadata, pdf.render(title, content));
        var mediaType = new MediaType("multipart", "related", Map.of("boundary", boundary));

        var result = legacyFileId == null ? google.upload(userId, UPLOAD, mediaType, body)
                : google.updateDriveFile(userId, updateUri(legacyFileId), mediaType, body);
        String id = result.path("id").asText("");
        if (id.isBlank()) {
            throw new GoogleWorkspaceException();
        }
        return id;
    }

    private static URI updateUri(String id) {
        return UriComponentsBuilder.fromUriString(UPLOAD_FILES).pathSegment("{id}")
                .queryParam("uploadType", "multipart").queryParam("fields", "id")
                .encode().buildAndExpand(id).toUri();
    }

    private static byte[] multipart(String boundary, String metadata, byte[] pdf) {
        var body = new ByteArrayOutputStream();
        body.writeBytes(("--" + boundary + "\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n"
                + metadata + "\r\n--" + boundary + "\r\nContent-Type: application/pdf\r\n\r\n")
                .getBytes(StandardCharsets.UTF_8));
        body.writeBytes(pdf);
        body.writeBytes(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.US_ASCII));
        return body.toByteArray();
    }
}
