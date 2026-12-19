package com.agentu.job;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

import com.agentu.ai.AIService;
import com.agentu.ai.TaskType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Turns one Gmail message into a job posting.
 *
 * <p>The provider is asked first, because a configured model can read emails the demo rules do not
 * understand. The M1 mock answers with prose and the parser rejects it, so the deterministic
 * {@link RuleBasedJobExtractor} keeps the demo working. That fallback is logged at DEBUG; a real
 * provider failure is logged at WARN because it usually means the key or endpoint is wrong.</p>
 */
@Service
class JobExtractionService {

    private static final Logger log = LoggerFactory.getLogger(JobExtractionService.class);
    private static final int BODY_LIMIT = 4000;

    private final AIService ai;
    private final JobExtractionParser parser;
    private final RuleBasedJobExtractor rules;

    JobExtractionService(AIService ai, JobExtractionParser parser, RuleBasedJobExtractor rules) {
        this.ai = ai;
        this.parser = parser;
        this.rules = rules;
    }

    /**
     * Extracts one job posting.
     *
     * @param message Gmail message
     * @return the posting, or empty when the email is not a job posting
     */
    Optional<JobExtraction> extract(GmailAdapter.Message message) {
        Objects.requireNonNull(message, "message");

        if (isChatGptApplicationAdvice(message)) {
            return Optional.empty();
        }

        Optional<JobExtraction> fromAi = askProvider(message);
        Optional<JobExtraction> fromRules = rules.extract(message);

        if (fromAi.isPresent() && fromRules.isPresent()) {
            return Optional.of(merge(fromAi.get(), fromRules.get()));
        }
        if (fromAi.isPresent()) {
            return Optional.of(withOriginalEmail(fromAi.get(), message));
        }
        if (fromRules.isEmpty()) {
            log.debug("Message {} is not a job posting", message.externalId());
        }
        return fromRules;
    }

    private static boolean isChatGptApplicationAdvice(GmailAdapter.Message message) {
        if (!"Tailor your application to the job".equalsIgnoreCase(
                Objects.toString(message.subject(), "").strip())) {
            return false;
        }
        String sender = Objects.toString(message.sender(), "").strip().toLowerCase(Locale.ROOT);
        int addressStart = sender.lastIndexOf('<');
        String name = addressStart < 0 ? sender : sender.substring(0, addressStart).strip();
        String address = addressStart < 0 ? sender : sender.substring(addressStart + 1).replaceFirst(">$", "");
        int domainStart = address.lastIndexOf('@');
        String domain = domainStart < 0 ? "" : address.substring(domainStart + 1);
        return "chatgpt".equals(name) || "\"chatgpt\"".equals(name)
                || domain.equals("openai.com") || domain.endsWith(".openai.com")
                || domain.equals("chatgpt.com") || domain.endsWith(".chatgpt.com");
    }

    private Optional<JobExtraction> askProvider(GmailAdapter.Message message) {
        try {
            return parser.parse(ai.run(TaskType.JOB_EXTRACT, prompt(message)));
        } catch (RuntimeException exception) {
            log.warn("AI job extraction failed for message {}; using the rule-based extractor",
                    message.externalId(), exception);
            return Optional.empty();
        }
    }

    private static String prompt(GmailAdapter.Message message) {
        String body = message.body() == null ? "" : message.body();
        if (body.length() > BODY_LIMIT) {
            body = body.substring(0, BODY_LIMIT);
        }
        return """
                Decide whether this email is a job posting. When it is, extract the role, company,
                location, employment type, a short requirements summary, the skills and the
                application link. Reply with one JSON object using the keys isJob, role, company,
                location, employmentType, requirements, skills, applyUrl. Reply {"isJob":false}
                when the email is not a job posting.

                Subject: %s
                Body: %s
                """.formatted(message.subject(), body);
    }

    private static JobExtraction merge(JobExtraction ai, JobExtraction rules) {
        return new JobExtraction(
                ai.role(),
                ai.company(),
                firstNonNull(ai.location(), rules.location()),
                firstNonNull(ai.employmentType(), rules.employmentType()),
                firstNonNull(ai.summary(), rules.summary()),
                firstNonNull(ai.skills(), rules.skills()),
                firstNonNull(ai.applyUrl(), rules.applyUrl()),
                firstNonNull(ai.originalEmail(), rules.originalEmail()));
    }

    private static JobExtraction withOriginalEmail(JobExtraction extraction, GmailAdapter.Message message) {
        if (extraction.originalEmail() != null) {
            return extraction;
        }
        String original = message.subject() == null || message.subject().isBlank()
                ? Objects.toString(message.body(), "")
                : message.subject() + "\n\n" + Objects.toString(message.body(), "");
        return new JobExtraction(
                extraction.role(),
                extraction.company(),
                extraction.location(),
                extraction.employmentType(),
                extraction.summary(),
                extraction.skills(),
                extraction.applyUrl(),
                original);
    }

    private static String firstNonNull(String first, String second) {
        return first != null ? first : second;
    }
}
