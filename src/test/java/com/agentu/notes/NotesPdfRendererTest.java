package com.agentu.notes;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NotesPdfRendererTest {

    @Test
    void rendersReadableMarkdownAndPaginatesATableJoinedToProse() throws Exception {
        var markdown = new StringBuilder("""
                ## Key concepts
                Compare the following:
                | Rule | Example |
                | --- | --- |
                | Weighted average | μ ≥ 10 |
                """);
        for (int index = 0; index < 65; index++) {
            markdown.append("| Entry ").append(index).append(" | An explanation |\n");
        }
        markdown.append("""

                - **Review** the examples.
                - Check your answers.

                ```java
                int total = 10;
                ```
                """);

        byte[] result = new NotesPdfRenderer().render("Statistics & practice", markdown.toString());
        try (var pdf = Loader.loadPDF(result)) {
            assertThat(pdf.getNumberOfPages()).isGreaterThan(1);
            var text = new PDFTextStripper().getText(pdf);
            assertThat(text).contains("Statistics & practice", "Key concepts", "Weighted average",
                    "μ ≥ 10", "Entry 64", "Review the examples.", "int total = 10;");
            assertThat(text).doesNotContain("| --- |");
        }
    }
}
