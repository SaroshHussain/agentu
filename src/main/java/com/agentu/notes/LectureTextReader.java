package com.agentu.notes;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.UUID;

import com.agentu.classroom.ClassroomAdapter;
import com.agentu.common.persistence.CourseMaterial;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
class LectureTextReader {

    private static final String PDF = "application/pdf";
    private static final String DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    private static final int MAX_FILE_BYTES = 10 * 1024 * 1024;
    private static final int MAX_TEXT_CHARS = 100_000;

    private final ClassroomAdapter classroom;

    LectureTextReader(ClassroomAdapter classroom) {
        this.classroom = classroom;
    }

    void requireSupported(CourseMaterial material) {
        String type = mediaType(material);
        if (!PDF.equals(type) && !DOCX.equals(type)) {
            throw new NotesApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MATERIAL",
                    "Notes generation supports PDF and DOCX files.");
        }
    }

    String read(UUID userId, CourseMaterial material) {
        byte[] source;
        try (var stream = classroom.openMaterial(userId, material.getExternalId())) {
            source = stream.readNBytes(MAX_FILE_BYTES + 1);
        } catch (IOException | IllegalStateException | NoSuchElementException exception) {
            throw new NotesApiException(HttpStatus.BAD_GATEWAY, "MATERIAL_UNAVAILABLE",
                    "The lecture file could not be downloaded.");
        }
        if (source.length > MAX_FILE_BYTES) {
            throw new NotesApiException(HttpStatus.PAYLOAD_TOO_LARGE, "MATERIAL_TOO_LARGE",
                    "The lecture file exceeds 10 MiB.");
        }

        String text;
        try {
            text = (PDF.equals(mediaType(material)) ? readPdf(source) : readDocx(source)).strip();
        } catch (IOException | RuntimeException exception) {
            throw new NotesApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_MATERIAL",
                    "The lecture file could not be read as PDF or DOCX.");
        }
        if (text.isBlank()) {
            throw new NotesApiException(HttpStatus.UNPROCESSABLE_CONTENT, "EMPTY_MATERIAL",
                    "The lecture file contains no readable text.");
        }
        if (text.length() > MAX_TEXT_CHARS) {
            throw new NotesApiException(HttpStatus.PAYLOAD_TOO_LARGE, "MATERIAL_TOO_LARGE",
                    "The extracted lecture text exceeds 100,000 characters.");
        }
        return text;
    }

    private String readPdf(byte[] source) throws IOException {
        try (var pdf = Loader.loadPDF(source)) {
            return new PDFTextStripper().getText(pdf);
        }
    }

    private String readDocx(byte[] source) throws IOException {
        try (var document = new XWPFDocument(new ByteArrayInputStream(source));
             var extractor = new XWPFWordExtractor(document)) {
            return extractor.getText();
        }
    }

    private String mediaType(CourseMaterial material) {
        String type = material.getContentType();
        int parameters = type.indexOf(';');
        return (parameters < 0 ? type : type.substring(0, parameters)).strip().toLowerCase(Locale.ROOT);
    }
}
