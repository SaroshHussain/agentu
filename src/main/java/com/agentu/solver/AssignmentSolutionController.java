package com.agentu.solver;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

import com.agentu.auth.CurrentUser;
import com.agentu.auth.InvalidSessionException;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/assignments/{id}/solution")
class AssignmentSolutionController {

    private static final MediaType DOCX =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.wordprocessingml.document");

    private static final Pattern ROLL_EMAIL = Pattern.compile(
            "([0-9]+)@students\\.au\\.edu\\.pk", Pattern.CASE_INSENSITIVE);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM uuuu", Locale.ENGLISH)
            .withZone(ZoneId.of("Asia/Karachi"));

    private final AssignmentSolutionService solutions;
    private final CurrentUser currentUser;

    AssignmentSolutionController(AssignmentSolutionService solutions, CurrentUser currentUser) {
        this.solutions = solutions;
        this.currentUser = currentUser;
    }

    @PostMapping
    AssignmentSolutionService.Status generate(@PathVariable UUID id) {
        return solutions.start(userId(), id);
    }

    @GetMapping
    AssignmentSolutionService.Status status(@PathVariable UUID id) {
        return solutions.status(userId(), id);
    }

    @GetMapping("/document")
    ResponseEntity<byte[]> document(@PathVariable UUID id,
                                    @RequestParam(defaultValue = "") String submittedTo) throws IOException {
        var content = solutions.document(userId(), id);
        byte[] bytes;
        try (var doc = new XWPFDocument(); var output = new ByteArrayOutputStream()) {
            var title = doc.createParagraph().createRun();
            title.setBold(true);
            title.setFontSize(20);
            title.setText(content.title());
            doc.createParagraph().createRun().setText("AI-generated worked solution. Review it before using it.");
            write(doc, "Student: " + content.student());
            var rollNumber = ROLL_EMAIL.matcher(content.email());
            if (rollNumber.matches()) {
                write(doc, "Roll number: " + rollNumber.group(1));
            }
            write(doc, "Course: " + content.course());
            if (!submittedTo.isBlank()) {
                write(doc, "Submitted to: " + submittedTo.strip().lines().findFirst().orElse(""));
            }
            write(doc, "Date: " + DATE.format(content.date()));
            boolean code = false;
            for (String line : content.solution().split("\\R", -1)) {
                if (line.stripLeading().startsWith("```")) {
                    code = !code;
                    continue;
                }
                var paragraph = doc.createParagraph();
                var run = paragraph.createRun();
                if (!code && line.matches("^#{1,6} .+")) {
                    run.setBold(true);
                    run.setFontSize(14);
                    run.setText(line.replaceFirst("^#{1,6} ", ""));
                } else {
                    if (code) {
                        run.setFontFamily("Consolas");
                        paragraph.setSpacingAfter(0);
                    }
                    run.setText(line);
                }
            }
            doc.write(output);
            bytes = output.toByteArray();
        }
        return ResponseEntity.ok().contentType(DOCX)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("assignment-solution.docx").build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(bytes);
    }

    private static void write(XWPFDocument document, String text) {
        document.createParagraph().createRun().setText(text);
    }

    private UUID userId() {
        return currentUser.current()
                .orElseThrow(() -> new InvalidSessionException("A valid bearer session is required")).id();
    }
}
