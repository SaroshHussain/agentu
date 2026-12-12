package com.agentu.notes;

import java.io.IOException;
import java.io.InputStream;
import java.io.PushbackInputStream;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.stereotype.Component;

@Component
class LectureTextExtractor {

    private static final String PDF = "application/pdf";
    private static final String DOCX =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document";

    boolean supports(String contentType) {
        return PDF.equals(contentType) || DOCX.equals(contentType);
    }

    String extract(String contentType, InputStream source) {
        if (!supports(contentType)) {
            throw new IllegalArgumentException("Unsupported lecture file format. Use PDF or DOCX.");
        }

        String text;
        var document = new PushbackInputStream(source);
        try {
            int firstByte = document.read();
            if (firstByte == -1) {
                text = "";
            } else {
                document.unread(firstByte);
                text = PDF.equals(contentType) ? extractPdf(document) : extractDocx(document);
            }
        } catch (IOException | RuntimeException exception) {
            throw new IllegalArgumentException("The lecture file is corrupted or could not be read.", exception);
        }
        if (text.isBlank()) {
            throw new IllegalArgumentException("The lecture file contains no readable text.");
        }
        return text.strip();
    }

    private String extractPdf(InputStream source) throws IOException {
        try (var pdf = Loader.loadPDF(source.readAllBytes())) {
            return new PDFTextStripper().getText(pdf);
        }
    }

    private String extractDocx(InputStream source) throws IOException {
        try (var docx = new XWPFDocument(source); var extractor = new XWPFWordExtractor(docx)) {
            return extractor.getText();
        }
    }
}
