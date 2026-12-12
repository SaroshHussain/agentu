package com.agentu.notes;

import java.util.List;
import java.util.Locale;

final class NotesContent {

    private static final List<String> HEADINGS = List.of("Overview", "Key concepts", "Important definitions",
            "Practical explanations", "Final summary");

    private NotesContent() {
    }

    static String structured(String generated, String lecture) {
        if (generated != null && HEADINGS.stream().allMatch(heading -> hasHeading(generated, heading))) {
            return generated.strip();
        }

        // The M2 mock returns a generic sentence. Use lecture text to keep every section grounded.
        var lines = lecture.lines().map(String::strip).filter(line -> !line.isBlank()).toList();
        String title = lines.getFirst();
        var concepts = lines.stream().skip(1).filter(line -> !isPractice(line) && !isSummary(line)).toList();
        var practical = lines.stream().filter(NotesContent::isPractice).toList();
        var summary = lines.stream().filter(NotesContent::isSummary).findFirst()
                .map(line -> line.substring("Summary:".length()).strip())
                .orElse(concepts.isEmpty() ? title : concepts.getLast());

        return """
                ## Overview
                %s

                ## Key concepts
                %s

                ## Important definitions
                %s

                ## Practical explanations
                %s

                ## Final summary
                %s
                """.formatted(title,
                bullets(concepts, title),
                bullets(concepts.stream().filter(NotesContent::isDefinition).toList(), "Review the key concepts above."),
                bullets(practical, "Review how the key concepts apply to the lecture topic."),
                summary).strip();
    }

    private static boolean hasHeading(String text, String heading) {
        return text.lines().anyMatch(line -> line.strip().equalsIgnoreCase("## " + heading));
    }

    private static boolean isPractice(String line) {
        var lower = line.toLowerCase(Locale.ROOT);
        return lower.startsWith("example:") || lower.startsWith("exercise:") || lower.startsWith("use ");
    }

    private static boolean isSummary(String line) {
        return line.regionMatches(true, 0, "Summary:", 0, "Summary:".length());
    }

    private static boolean isDefinition(String line) {
        String lower = line.toLowerCase(Locale.ROOT);
        return lower.contains(" describes ") || lower.contains(" returns ") || lower.contains(" retains ")
                || lower.contains(" means ") || lower.contains(" is ");
    }

    private static String bullets(List<String> lines, String fallback) {
        return lines.isEmpty() ? fallback : "- " + String.join("\n- ", lines);
    }
}
