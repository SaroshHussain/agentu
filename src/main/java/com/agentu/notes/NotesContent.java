package com.agentu.notes;

import java.util.List;
import java.util.Locale;

public final class NotesContent {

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

    public static Sections sections(String content) {
        var overview = new StringBuilder();
        var concepts = new StringBuilder();
        var definitions = new StringBuilder();
        var example = new StringBuilder();
        var summary = new StringBuilder();
        String section = "";
        for (String line : content.lines().toList()) {
            String heading = line.strip().toLowerCase(Locale.ROOT);
            if (heading.equals("## overview")) {
                section = "overview";
            } else if (heading.equals("## key concepts")) {
                section = "concepts";
            } else if (heading.equals("## important definitions")) {
                section = "definitions";
            } else if (heading.equals("## practical explanations")) {
                section = "example";
            } else if (heading.equals("## final summary")) {
                section = "summary";
            } else {
                switch (section) {
                    case "overview" -> append(overview, line);
                    case "concepts" -> append(concepts, line);
                    case "definitions" -> append(definitions, line);
                    case "example" -> append(example, line);
                    case "summary" -> append(summary, line);
                    default -> {
                    }
                }
            }
        }
        return new Sections(value(overview), value(concepts), value(definitions), value(example), value(summary));
    }

    private static void append(StringBuilder target, String line) {
        if (!line.isBlank()) {
            if (!target.isEmpty()) {
                target.append('\n');
            }
            target.append(line.strip());
        }
    }

    private static String value(StringBuilder value) {
        return value.isEmpty() ? "Not available." : value.toString();
    }

    public record Sections(String overview, String concepts, String definitions, String example, String summary) {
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
