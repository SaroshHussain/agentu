package com.agentu.notes;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LectureTextExtractorTest {

    private static final String PDF = "application/pdf";
    private static final String DOCX =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document";

    private final LectureTextExtractor extractor = new LectureTextExtractor();

    @Test
    void extractsTextFromBothLectureFixtures() throws IOException {
        try (var pdf = resource("cohesion-and-coupling.pdf");
             var docx = resource("sql-joins.docx")) {
            assertThat(extractor.extract(PDF, pdf)).contains("Cohesion", "Coupling");
            assertThat(extractor.extract(DOCX, docx)).contains("INNER JOIN", "LEFT JOIN");
        }
    }

    @Test
    void extractsPlainTextLectureMaterial() {
        assertThat(extractor.extract("text/plain", bytes("Mobile app lifecycle".getBytes(
                java.nio.charset.StandardCharsets.UTF_8)))).isEqualTo("Mobile app lifecycle");
    }

    @Test
    void rejectsUnsupportedAndCorruptMaterials() {
        assertThatThrownBy(() -> extractor.extract("application/zip", bytes(new byte[0])))
                .hasMessageContaining("Unsupported");
        for (String format : new String[]{PDF, DOCX}) {
            assertThatThrownBy(() -> extractor.extract(format, bytes(new byte[]{1, 2, 3})))
                    .hasMessageContaining("corrupted");
            assertThatThrownBy(() -> extractor.extract(format, bytes(new byte[0])))
                    .hasMessageContaining("no readable text");
        }
    }

    @Test
    void rejectsValidDocumentsWithoutReadableText() throws IOException {
        try (var pdf = new PDDocument(); var out = new ByteArrayOutputStream()) {
            pdf.addPage(new PDPage());
            pdf.save(out);
            assertThatThrownBy(() -> extractor.extract(PDF, bytes(out.toByteArray())))
                    .hasMessageContaining("no readable text");
        }
        try (var docx = new XWPFDocument(); var out = new ByteArrayOutputStream()) {
            docx.createParagraph();
            docx.write(out);
            assertThatThrownBy(() -> extractor.extract(DOCX, bytes(out.toByteArray())))
                    .hasMessageContaining("no readable text");
        }
    }

    private InputStream resource(String name) throws IOException {
        return new ClassPathResource("mock/materials/" + name).getInputStream();
    }

    private ByteArrayInputStream bytes(byte[] content) {
        return new ByteArrayInputStream(content);
    }
}
