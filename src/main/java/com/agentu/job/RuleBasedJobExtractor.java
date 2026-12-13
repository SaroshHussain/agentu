package com.agentu.job;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/**
 * Deterministic extractor used when the AI provider does not return structured JSON.
 *
 * <p>The mock LLM adapter in M1 answers with prose, so the demo needs a predictable way to keep the
 * six S0 fixtures honest: three emails are job postings and three are not. An email counts as a job
 * only when it carries both an application link and a hiring signal, which is why the library,
 * lab-room and society emails are rejected even though two of them mention SQL.</p>
 *
 * <p>For a Gmail message without a company in its subject, use the sender as the listing source
 * when the subject contains a hiring signal.</p>
 */
@Component
class RuleBasedJobExtractor {

    private static final Pattern URL = Pattern.compile("https?://[^\\s<>\"']+");
    private static final Pattern HIRING_SIGNAL = Pattern.compile(
            "(?i)\\b(?:apply|application|hiring|vacanc(?:y|ies)|opening|position|internship|"
                    + "intern|trainee|recruit(?:ing|ment)?|job)\\b");
    private static final Pattern COMPANY_SEPARATOR = Pattern.compile("(?i)\\s+at\\s+");
    private static final Pattern TRAILING_LABEL = Pattern.compile(
            "(?i)\\s+(?:opening|position|role|vacancy|opportunity)$");
    private static final Pattern OFFICE_CITY = Pattern.compile("\\b([A-Z][a-zA-Z]+)\\s+office\\b");
    private static final Pattern CITY = Pattern.compile("\\b(?:in|near)\\s+([A-Z][a-zA-Z]+(?:\\s+[A-Z][a-zA-Z]+)?)");
    private static final Pattern INTERNSHIP = Pattern.compile("(?i)\\bintern(?:ship)?\\b");
    private static final Pattern PART_TIME = Pattern.compile("(?i)\\bpart[\\s-]?time\\b");
    private static final Pattern FULL_TIME = Pattern.compile("(?i)\\b(?:full[\\s-]?time|permanent)\\b");
    private static final Pattern CONTRACT = Pattern.compile("(?i)\\bcontract(?:or)?\\b");
    private static final Pattern FIRST_SENTENCE = Pattern.compile("^(.+?[.!?])(?:\\s|$)");
    private static final int SUMMARY_LIMIT = 240;

    private static final Map<String, Pattern> SKILLS = skillPatterns(
            "Java", "SQL", "Git", "Python", "JavaScript", "TypeScript", "Spring", "React",
            "Node.js", "C++", "C#", "HTML", "CSS", "Linux", "Excel", "REST");

    /**
     * Extracts a job posting from one email.
     *
     * @param message Gmail message from the adapter
     * @return the extracted posting, or empty when the email is not a job posting
     */
    Optional<JobExtraction> extract(GmailAdapter.Message message) {
        Objects.requireNonNull(message, "message");

        String subject = clean(message.subject());
        String body = clean(message.body());
        String text = subject + "\n" + body;

        String applyUrl = applicationUrl(text);
        boolean looksLikeJob = HIRING_SIGNAL.matcher(text).find();
        if (applyUrl == null || !looksLikeJob) {
            return Optional.empty();
        }

        String role = role(subject);
        String company = company(subject);
        if (company.isEmpty() && message.sender() != null && HIRING_SIGNAL.matcher(subject).find()) {
            String sender = message.sender().strip();
            int addressStart = sender.lastIndexOf('<');
            company = addressStart > 0 ? sender.substring(0, addressStart).strip().replaceFirst("^\"(.*)\"$", "$1")
                    : sender;
        }
        if (role.isEmpty() || company.isEmpty()) {
            return Optional.empty();
        }

        return Optional.of(new JobExtraction(
                column(role),
                column(company),
                location(body),
                employmentType(text),
                summary(body, subject),
                skills(text),
                applyUrl,
                subject.isEmpty() ? body : subject + "\n\n" + body));
    }

    private static String role(String subject) {
        String role = COMPANY_SEPARATOR.split(subject, 2)[0];
        role = TRAILING_LABEL.matcher(role).replaceFirst("");
        return stripTrailingPunctuation(role).strip();
    }

    private static String company(String subject) {
        String[] parts = COMPANY_SEPARATOR.split(subject, 2);
        if (parts.length < 2) {
            return "";
        }
        return stripTrailingPunctuation(parts[1]).strip();
    }

    private static String location(String body) {
        Matcher office = OFFICE_CITY.matcher(body);
        if (office.find()) {
            return office.group(1);
        }
        Matcher city = CITY.matcher(body);
        return city.find() ? city.group(1) : null;
    }

    private static String employmentType(String text) {
        if (INTERNSHIP.matcher(text).find()) {
            return "Internship";
        }
        if (PART_TIME.matcher(text).find()) {
            return "Part-time";
        }
        if (FULL_TIME.matcher(text).find()) {
            return "Full-time";
        }
        if (CONTRACT.matcher(text).find()) {
            return "Contract";
        }
        return null;
    }

    private static String skills(String text) {
        List<String> found = SKILLS.entrySet().stream()
                .filter(entry -> entry.getValue().matcher(text).find())
                .map(Map.Entry::getKey)
                .toList();
        return found.isEmpty() ? null : String.join(", ", found);
    }

    private static String summary(String body, String subject) {
        String text = body.isEmpty() ? subject : body;
        Matcher sentence = FIRST_SENTENCE.matcher(text);
        String summary = sentence.find() ? sentence.group(1) : text;
        return summary.length() <= SUMMARY_LIMIT
                ? summary
                : summary.substring(0, SUMMARY_LIMIT).strip() + "…";
    }

    private static String applicationUrl(String text) {
        Matcher matcher = URL.matcher(text);
        while (matcher.find()) {
            String candidate = stripTrailingPunctuation(matcher.group());
            if (candidate.startsWith("https://")) {
                return candidate;
            }
        }
        return null;
    }

    private static String stripTrailingPunctuation(String value) {
        int end = value.length();
        while (end > 0 && ".,;:!?)]}".indexOf(value.charAt(end - 1)) >= 0) {
            end--;
        }
        return value.substring(0, end);
    }

    private static String column(String value) {
        return value.substring(0, value.offsetByCodePoints(0, Math.min(255, value.codePointCount(0, value.length()))));
    }

    private static String clean(String value) {
        return value == null ? "" : value.replace("\r\n", "\n").strip();
    }

    private static Map<String, Pattern> skillPatterns(String... skills) {
        Map<String, Pattern> patterns = new LinkedHashMap<>();
        for (String skill : skills) {
            patterns.put(skill, Pattern.compile(
                    "(?i)(?<![a-z0-9])" + Pattern.quote(skill) + "(?![a-z0-9])"));
        }
        return java.util.Collections.unmodifiableMap(patterns);
    }
}
