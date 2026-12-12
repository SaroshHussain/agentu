package com.agentu.job;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads the JSON object the AI provider is asked to return for a job email.
 *
 * <p>Providers wrap JSON in prose or fenced code blocks often enough that the parser looks for the
 * outermost braces instead of trusting the whole answer. Anything that is not a job object is
 * reported as empty, which sends {@link JobExtractionService} to the rule-based fallback.</p>
 */
@Component
class JobExtractionParser {

    private final ObjectMapper mapper = JsonMapper.builder().build();

    /**
     * Parses one AI answer.
     *
     * @param aiOutput raw provider answer; may be null
     * @return the extracted posting, or empty when the answer is not a usable job object
     */
    Optional<JobExtraction> parse(String aiOutput) {
        String json = jsonObject(aiOutput);
        if (json == null) {
            return Optional.empty();
        }

        JsonNode root;
        try {
            root = mapper.readTree(json);
        } catch (JacksonException exception) {
            return Optional.empty();
        }
        if (root == null || !root.isObject()) {
            return Optional.empty();
        }
        if (root.has("isJob") && !root.get("isJob").asBoolean(true)) {
            return Optional.empty();
        }

        String role = text(root, "role", "title");
        String company = text(root, "company", "employer");
        if (role.isEmpty() || company.isEmpty()) {
            return Optional.empty();
        }

        return Optional.of(new JobExtraction(
                role,
                company,
                textOrNull(root, "location"),
                textOrNull(root, "employmentType", "type"),
                textOrNull(root, "summary", "requirements"),
                skills(root),
                textOrNull(root, "applyUrl", "url"),
                textOrNull(root, "originalEmail", "email")));
    }

    private static String jsonObject(String output) {
        if (output == null) {
            return null;
        }
        int start = output.indexOf('{');
        int end = output.lastIndexOf('}');
        return start >= 0 && end > start ? output.substring(start, end + 1) : null;
    }

    private static String text(JsonNode node, String... names) {
        for (String name : names) {
            JsonNode value = node.get(name);
            if (value != null && !value.isNull()) {
                String text = value.asString("").strip();
                if (!text.isEmpty()) {
                    return text;
                }
            }
        }
        return "";
    }

    private static String textOrNull(JsonNode node, String... names) {
        String text = text(node, names);
        return text.isEmpty() ? null : text;
    }

    private static String skills(JsonNode root) {
        JsonNode node = root.get("skills");
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isArray()) {
            List<String> items = new ArrayList<>();
            for (JsonNode item : node) {
                String value = item.asString("").strip();
                if (!value.isEmpty()) {
                    items.add(value);
                }
            }
            return items.isEmpty() ? null : String.join(", ", items);
        }
        String value = node.asString("").strip();
        return value.isEmpty() ? null : value;
    }
}
