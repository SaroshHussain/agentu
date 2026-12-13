package com.agentu.notes;

import java.io.IOException;
import java.io.InputStream;
import java.io.PushbackInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.sl.extractor.SlideShowExtractor;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xssf.extractor.XSSFExcelExtractor;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.stereotype.Component;

@Component
public class LectureTextExtractor {

    private static final String PDF = "application/pdf";
    private static final String DOCX =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document";

    private static final String PPTX = "application/vnd.openxmlformats-officedocument.presentationml.presentation";

    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final Set<String> TEXT_TYPES = Set.of("text/plain", "text/csv", "text/markdown");
    private static final int MAX_CHARS = 120_000;

    public boolean supports(String contentType) {
        return PDF.equals(contentType) || DOCX.equals(contentType) || PPTX.equals(contentType)
                || XLSX.equals(contentType) || TEXT_TYPES.contains(contentType);
    }

    public String extract(String contentType, InputStream source) {
        if (!supports(contentType)) {
            throw new IllegalArgumentException("Unsupported lecture file format. Use PDF, DOCX, PPTX, XLSX, or a text file.");
        }

        String text;
        var document = new PushbackInputStream(source);
        try {
            int firstByte = document.read();
            if (firstByte == -1) {
                text = "";
            } else {
                document.unread(firstByte);
                text = switch (contentType) {
                    case PDF -> extractPdf(document);
                    case DOCX -> extractDocx(document);
                    case PPTX -> extractPptx(document);
                    case XLSX -> extractXlsx(document);
                    default -> new String(document.readAllBytes(), StandardCharsets.UTF_8);
                };
            }
        } catch (IOException | RuntimeException exception) {
            throw new IllegalArgumentException("The lecture file is corrupted or could not be read.", exception);
        }
        if (text.isBlank()) {
            throw new IllegalArgumentException("The lecture file contains no readable text.");
        }
        if (text.length() > MAX_CHARS) {
            throw new IllegalArgumentException("This material is too long to generate notes in one request.");
        }
        return text.strip();
    }

    private String extractPdf(InputStream source) throws IOException {
        try (var pdf = Loader.loadPDF(source.readAllBytes())) {
            return new PDFTextStripper().getText(pdf);
        }
    }

    private String extractPptx(InputStream source) throws IOException {
        try (var slides = new XMLSlideShow(source); var extractor = new SlideShowExtractor<>(slides)) {
            return extractor.getText();
        }
    }

    private String extractXlsx(InputStream source) throws IOException {
        try (var workbook = new XSSFWorkbook(source); var extractor = new XSSFExcelExtractor(workbook)) {
            return extractor.getText();
        }
    }

    private String extractDocx(InputStream source) throws IOException {
        try (var docx = new XWPFDocument(source); var extractor = new XWPFWordExtractor(docx)) {
            return extractor.getText();
        }
    }
}
