package com.agentu.notes;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.regex.Pattern;

import com.openhtmltopdf.outputdevice.helper.ExternalResourceControlPriority;
import com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.FontStyle;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

@Component
@Profile("google-oauth")
class NotesPdfRenderer {

    private static final String BODY_FONT = "Notes Sans";
    private static final String CODE_FONT = "Notes Mono";
    private static final Pattern TABLE_SEPARATOR = Pattern.compile(
            "^\\s*\\|?\\s*:?-+:?\\s*(?:\\|\\s*:?-+:?\\s*)+\\|?\\s*$");
    private static final Pattern FENCE = Pattern.compile("^ {0,3}(`{3,}|~{3,})(.*)$");

    private static final String PAGE = """
            <html xmlns="http://www.w3.org/1999/xhtml" lang="en">
            <head><title>%s</title>
            <style>
              @page {
                size: A4; margin: 18mm 18mm 20mm;
                @bottom-left { content: "AgentU study notes"; color: #546759; font-size: 9pt; }
                @bottom-right { content: counter(page) " / " counter(pages); color: #546759; font-size: 9pt; }
              }
              body { font-family: "Notes Sans", sans-serif; font-size: 10pt; line-height: 1.55; color: #162b20; }
              .note-title { font-size: 23pt; margin: 0 0 7mm; border-bottom: 1pt solid #b5c8ba;
                            padding-bottom: 4mm; }
              h1, h2, h3, h4, h5, h6 { color: #173f2c; page-break-after: avoid; margin: 5mm 0 1.5mm; }
              h1 { font-size: 18pt; } h2 { font-size: 15pt; } h3 { font-size: 12pt; }
              p { margin: 0 0 2.8mm; orphans: 2; widows: 2; }
              ul, ol { padding-left: 6mm; margin: 1mm 0 3mm; }
              li { margin-bottom: 0.8mm; }
              blockquote { margin: 3mm 0; padding: 2mm 0 1mm 4mm; border-left: 2pt solid #86a793; }
              code { font-family: "Notes Mono", monospace; font-size: 9pt; background: #eef4ef; }
              pre { padding: 3mm; background: #eef4ef; white-space: pre-wrap; word-wrap: break-word; }
              table { width: 100%%; table-layout: fixed; border-collapse: collapse; margin: 3mm 0 4mm;
                      -fs-table-paginate: paginate; }
              th, td { border: 0.6pt solid #a7baac; padding: 2mm; vertical-align: top; word-wrap: break-word; }
              th { background: #d9e8dc; text-align: left; }
              tbody tr:nth-child(even) { background: #f3f7f4; }
              a { color: #175d46; text-decoration: underline; word-wrap: break-word; }
            </style></head>
            <body><h1 class="note-title">%s</h1>%s</body></html>
            """;

    private final Parser parser = Parser.builder().extensions(List.of(TablesExtension.create())).build();
    private final HtmlRenderer html = HtmlRenderer.builder().extensions(List.of(TablesExtension.create()))
            .escapeHtml(true).sanitizeUrls(true).build();

    byte[] render(String title, String markdown) {
        String safeTitle = HtmlUtils.htmlEscape(title, "UTF-8");
        var builder = new PdfRendererBuilder();
        builder.withHtmlContent(PAGE.formatted(safeTitle, safeTitle,
                html.render(parser.parse(restoreTableBoundaries(markdown)))), null);
        // Generated markdown may reference classroom URLs, but rendering never fetches them.
        builder.useExternalResourceAccessControl((uri, type) -> false,
                ExternalResourceControlPriority.RUN_BEFORE_RESOLVING_URI);
        builder.useExternalResourceAccessControl((uri, type) -> false,
                ExternalResourceControlPriority.RUN_AFTER_RESOLVING_URI);
        builder.useFont(() -> font("DejaVuSans.ttf"), BODY_FONT, 400, FontStyle.NORMAL, true);
        builder.useFont(() -> font("DejaVuSans-Bold.ttf"), BODY_FONT, 700, FontStyle.NORMAL, true);
        builder.useFont(() -> font("DejaVuSans-Oblique.ttf"), BODY_FONT, 400, FontStyle.ITALIC, true);
        builder.useFont(() -> font("DejaVuSansMono.ttf"), CODE_FONT);
        try (var output = new ByteArrayOutputStream()) {
            builder.toStream(output);
            builder.run();
            return output.toByteArray();
        } catch (IOException exception) {
            throw new IllegalStateException("Could not render study notes as PDF", exception);
        }
    }

    private static InputStream font(String name) {
        return NotesPdfRenderer.class.getResourceAsStream("/fonts/" + name);
    }

    private static String restoreTableBoundaries(String markdown) {
        String[] lines = markdown.split("\\R", -1);
        var output = new StringBuilder(markdown.length());
        String fence = "";
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            var marker = FENCE.matcher(line);
            if (marker.matches()) {
                String run = marker.group(1);
                if (fence.isEmpty()) {
                    fence = run;
                } else if (run.startsWith(fence) && marker.group(2).isBlank()) {
                    fence = "";
                }
            }
            if (i > 0) {
                output.append('\n');
                if (fence.isEmpty() && i + 1 < lines.length && line.contains("|")
                        && TABLE_SEPARATOR.matcher(lines[i + 1]).matches() && !lines[i - 1].isBlank()) {
                    output.append('\n');
                }
            }
            output.append(line);
        }
        return output.toString();
    }
}
