package com.agentu.job;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.agentu.ai.AIService;
import com.agentu.ai.TaskType;
import com.agentu.common.sample.SampleIds;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for the Z2 extraction rules, the AI JSON parser and the Jobs-screen filters.
 *
 * <p>These run without Spring so they cover the branches the HTTP tests cannot reach cheaply: a
 * failing provider, a provider that answers JSON, and emails with unusual employment types.</p>
 */
class JobExtractionTest {

    private final RuleBasedJobExtractor rules = new RuleBasedJobExtractor();
    private final JobExtractionParser parser = new JobExtractionParser();

    @Test
    void fixturesContainSixEmailsOfWhichThreeAreJobs() {
        List<GmailAdapter.Message> messages = new MockGmailAdapter().listMessages(SampleIds.USER);

        assertThat(messages).hasSize(6);
        assertThat(messages).extracting(message -> rules.extract(message))
                .filteredOn(java.util.Optional::isPresent)
                .extracting(result -> result.orElseThrow().company())
                .containsExactlyInAnyOrder("Example Labs", "Northstar Systems", "Cedar Software");
    }

    @Test
    void ruleExtractorReadsEveryContractField() {
        JobExtraction job = rules.extract(message(
                "Summer Backend Internship at Northstar Systems",
                "Hi Zain, our Lahore office is hiring a backend intern. Java and SQL are enough. "
                        + "Apply at https://example.test/jobs/backend-intern by December 20."))
                .orElseThrow();

        assertThat(job.role()).isEqualTo("Summer Backend Internship");
        assertThat(job.company()).isEqualTo("Northstar Systems");
        assertThat(job.location()).isEqualTo("Lahore");
        assertThat(job.employmentType()).isEqualTo("Internship");
        assertThat(job.skills()).contains("Java", "SQL");
        assertThat(job.applyUrl()).isEqualTo("https://example.test/jobs/backend-intern");
        assertThat(job.summary()).contains("hiring a backend intern");
        assertThat(job.originalEmail()).contains("Hi Zain").contains("Lahore");
    }

    @Test
    void ruleExtractorStripsTrailingOpeningFromTheRole() {
        JobExtraction job = rules.extract(message(
                "Graduate QA Trainee opening at Cedar Software",
                "Cedar Software is hiring a full-time QA trainee in Islamabad. SQL required. "
                        + "Apply at https://example.test/jobs/qa-trainee."))
                .orElseThrow();

        assertThat(job.role()).isEqualTo("Graduate QA Trainee");
        assertThat(job.location()).isEqualTo("Islamabad");
        assertThat(job.employmentType()).isEqualTo("Full-time");
        assertThat(job.applyUrl()).isEqualTo("https://example.test/jobs/qa-trainee");
    }

    @Test
    void ruleExtractorIgnoresMailWithoutAnApplicationLink() {
        List<GmailAdapter.Message> messages = new MockGmailAdapter().listMessages(SampleIds.USER);

        assertThat(messages)
                .filteredOn(message -> message.externalId().startsWith("email-library")
                        || message.externalId().startsWith("email-lab")
                        || message.externalId().startsWith("email-society"))
                .allSatisfy(message -> assertThat(rules.extract(message)).isEmpty());
    }

    @Test
    void ruleExtractorRequiresAHiringSignalNextToTheLink() {
        assertThat(rules.extract(message("Library portal updated",
                "Read the newsletter at https://example.test/news"))).isEmpty();
        assertThat(rules.extract(message("No subject company",
                "We are hiring. Apply at https://example.test/jobs/unknown"))).isEmpty();
    }

    @Test
    void ruleExtractorHandlesPartTimeAndContractRoles() {
        JobExtraction partTime = rules.extract(message("Library Assistant at Campus Services",
                "Part-time role in Lahore. Apply at https://example.test/jobs/library-assistant"))
                .orElseThrow();
        assertThat(partTime.employmentType()).isEqualTo("Part-time");

        JobExtraction contract = rules.extract(message("Java Developer at Example Labs",
                "Contract role. Apply at https://example.test/jobs/contract-java"))
                .orElseThrow();
        assertThat(contract.employmentType()).isEqualTo("Contract");
    }

    @Test
    void parserReadsJsonWrappedInProseAndFences() {
        JobExtraction job = parser.decision("""
                Here is the result:
                ```json
                {"isJob": true, "role": "Backend Intern", "company": "Northstar Systems",
                 "location": "Lahore", "employmentType": "Internship",
                 "requirements": "Short summary", "skills": ["Java", "SQL"],
                 "applyUrl": "https://example.test/jobs/backend-intern"}
                ```
                """).job().orElseThrow();

        assertThat(job.role()).isEqualTo("Backend Intern");
        assertThat(job.company()).isEqualTo("Northstar Systems");
        assertThat(job.location()).isEqualTo("Lahore");
        assertThat(job.employmentType()).isEqualTo("Internship");
        assertThat(job.summary()).isEqualTo("Short summary");
        assertThat(job.skills()).isEqualTo("Java, SQL");
        assertThat(job.applyUrl()).isEqualTo("https://example.test/jobs/backend-intern");
        assertThat(job.originalEmail()).isNull();
    }

    @Test
    void parserRejectsAnswersThatAreNotAUsableJobObject() {
        assertThat(parser.decision(null).job()).isEmpty();
        assertThat(parser.decision("").job()).isEmpty();
        assertThat(parser.decision("Sample job: Java Intern at Example Labs.").job()).isEmpty();
        assertThat(parser.decision("{\"isJob\":false}").job()).isEmpty();
        assertThat(parser.decision("{\"isJob\":true,\"role\":\"Intern\"}").job()).isEmpty();
        assertThat(parser.decision("[1,2,3]").job()).isEmpty();
        assertThat(parser.decision("{not json}").job()).isEmpty();
    }

    @Test
    void servicePrefersStructuredProviderOutputAndFillsMissingFieldsFromRules() {
        GmailAdapter.Message message = message(
                "Summer Backend Internship at Northstar Systems",
                "Hi Zain, our Lahore office is hiring a backend intern. Apply at "
                        + "https://example.test/jobs/backend-intern");
        JobExtractionService service = new JobExtractionService(
                aiReturning("""
                        {"isJob":true,"role":"Backend Intern","company":"Northstar Systems",
                         "requirements":"AI summary","skills":["Java"]}
                        """),
                parser,
                rules);

        JobExtraction job = service.extract(message).orElseThrow();

        assertThat(job.role()).isEqualTo("Backend Intern");
        assertThat(job.summary()).isEqualTo("AI summary");
        assertThat(job.skills()).isEqualTo("Java");
        assertThat(job.location()).isEqualTo("Lahore");
        assertThat(job.employmentType()).isEqualTo("Internship");
        assertThat(job.applyUrl()).isEqualTo("https://example.test/jobs/backend-intern");
        assertThat(job.originalEmail()).contains("Hi Zain");
    }

    @Test
    void serviceFallsBackToRulesWhenTheProviderFails() {
        JobExtractionService service = new JobExtractionService(failingAi(), parser, rules);

        JobExtraction job = service.extract(message(
                "Java Intern at Example Labs",
                "Java and Git. Apply at https://example.test/jobs/java-intern")).orElseThrow();

        assertThat(job.role()).isEqualTo("Java Intern");
        assertThat(job.company()).isEqualTo("Example Labs");
    }

    @Test
    void servicePrefersCompleteProviderAnswerOverTheRules() {
        JobExtractionService service = new JobExtractionService(aiReturning("""
                {"isJob":true,"role":"Backend Intern","company":"Northstar Systems",
                 "location":"Lahore","employmentType":"Internship",
                 "requirements":"AI summary","skills":["Java","SQL"],
                 "applyUrl":"https://example.test/jobs/backend-intern",
                 "originalEmail":"Original text from the provider"}
                """), parser, rules);

        JobExtraction job = service.extract(message(
                "Summer Backend Internship at Northstar Systems",
                "Hi Zain, our Lahore office is hiring a backend intern. "
                        + "Apply at https://example.test/jobs/backend-intern.")).orElseThrow();

        assertThat(job.location()).isEqualTo("Lahore");
        assertThat(job.employmentType()).isEqualTo("Internship");
        assertThat(job.summary()).isEqualTo("AI summary");
        assertThat(job.skills()).isEqualTo("Java, SQL");
        assertThat(job.applyUrl()).isEqualTo("https://example.test/jobs/backend-intern");
        assertThat(job.originalEmail()).contains("Hi Zain").doesNotContain("Original text from the provider");
    }

    @Test
    void serviceKeepsAProviderJobThatTheRulesCannotParse() {
        JobExtractionService service = new JobExtractionService(aiReturning("""
                {"isJob":true,"role":"Platform Engineer","company":"Northstar Systems",
                 "location":"Lahore","employmentType":"Full-time"}
                """), parser, rules);

        JobExtraction job = service.extract(message("Platform Engineer",
                "We are hiring. Apply at https://example.test/jobs/platform")).orElseThrow();

        assertThat(job.role()).isEqualTo("Platform Engineer");
        assertThat(job.company()).isEqualTo("Northstar Systems");
        assertThat(job.originalEmail()).startsWith("Platform Engineer").contains("We are hiring");
    }

    @Test
    void serviceUsesTheBodyWhenAProviderJobHasNoSubject() {
        JobExtractionService service = new JobExtractionService(aiReturning("""
                {"isJob":true,"role":"Platform Engineer","company":"Northstar Systems"}
                """), parser, rules);

        JobExtraction job = service.extract(message("   ",
                "We are hiring. Apply at https://example.test/jobs/platform")).orElseThrow();

        assertThat(job.originalEmail()).isEqualTo("We are hiring. Apply at https://example.test/jobs/platform");
    }

    @Test
    void serviceTruncatesLongBodiesInThePrompt() {
        var captured = new java.util.concurrent.atomic.AtomicReference<String>();
        AIService ai = new AIService() {
            @Override
            public UUID submit(TaskType type, String input) {
                return UUID.randomUUID();
            }

            @Override
            public UUID submit(UUID userId, TaskType type, String input) {
                return submit(type, input);
            }

            @Override
            public String run(TaskType type, String input) {
                captured.set(input);
                return "{\"isJob\":true,\"role\":\"Engineer\",\"company\":\"Example Labs\"}";
            }
        };
        String longBody = "x".repeat(5000) + " Apply at https://example.test/jobs/long";

        new JobExtractionService(ai, parser, rules).extract(message("Engineer at Example Labs", longBody));

        assertThat(captured.get()).hasSizeLessThan(4900);
        assertThat(captured.get()).doesNotContain("x".repeat(4001));
    }

    @Test
    void serviceDoesNotOverrideExplicitNonJobClassificationWithKeywordRules() {
        JobExtractionService service = new JobExtractionService(aiReturning("{\"isJob\":false}"), parser, rules);

        assertThat(service.extract(message("Chat transcript: Software Engineer at Example Labs",
                "Example application link: https://example.test/jobs/backend-intern. "
                        + "This discussion is about what a hiring email looks like."))).isEmpty();
    }

    @Test
    void serviceDoesNotUseInventedApplicationLinksOrOriginalEmail() {
        JobExtractionService service = new JobExtractionService(aiReturning("""
                {"isJob":true,"role":"Platform Engineer","company":"Northstar Systems",
                 "applyUrl":"https://unrelated.test/job","originalEmail":"AI text"}
                """), parser, rules);

        JobExtraction job = service.extract(message("Platform Engineer at Northstar Systems",
                "Please reply to this email to apply.")).orElseThrow();

        assertThat(job.applyUrl()).isNull();
        assertThat(job.originalEmail()).contains("Please reply").doesNotContain("AI text");
    }

    @Test
    void serviceLeavesNonJobEmailsEmpty() {
        JobExtractionService service = new JobExtractionService(failingAi(), parser, rules);

        assertThat(service.extract(message("Library book due next week",
                "Your copy is due on December 17. Renew it through the library portal."))).isEmpty();
    }

    @Test
    void filtersMatchTheAndroidCategoryChips() {
        JobQuery.Listing internship = listing("Java Intern", "Example Labs", "Remote", "Internship", "Java, Git");
        JobQuery.Listing fullTime = listing("QA Trainee", "Cedar Software", "Islamabad", "Full-time", "SQL");
        JobQuery.Listing partTime = listing("Lab Assistant", "Campus Services", "Lahore", "Part-time", "Excel");
        List<JobQuery.Listing> jobs = List.of(internship, fullTime, partTime);

        assertThat(JobFilters.apply(jobs, null, null)).containsExactly(internship, fullTime, partTime);
        assertThat(JobFilters.apply(jobs, "all", " ")).containsExactly(internship, fullTime, partTime);
        assertThat(JobFilters.apply(jobs, "internship", null)).containsExactly(internship);
        assertThat(JobFilters.apply(jobs, "intern", null)).containsExactly(internship);
        assertThat(JobFilters.apply(jobs, "fulltime", null)).containsExactly(fullTime);
        assertThat(JobFilters.apply(jobs, "part-time", null)).containsExactly(partTime);
        assertThat(JobFilters.apply(jobs, "remote", null)).containsExactly(internship);
        assertThat(JobFilters.apply(jobs, "contract", null)).isEmpty();
    }

    @Test
    void filtersSearchTitleCompanyLocationAndSkills() {
        JobQuery.Listing internship = listing("Java Intern", "Example Labs", "Remote", "Internship", "Java, Git");
        JobQuery.Listing fullTime = listing("QA Trainee", "Cedar Software", "Islamabad", "Full-time", "SQL");
        List<JobQuery.Listing> jobs = List.of(internship, fullTime);

        assertThat(JobFilters.apply(jobs, null, "SQL")).containsExactly(fullTime);
        assertThat(JobFilters.apply(jobs, null, "LAHORE")).isEmpty();
        assertThat(JobFilters.apply(jobs, null, "islamabad")).containsExactly(fullTime);
        assertThat(JobFilters.apply(jobs, null, "cedar")).containsExactly(fullTime);
        assertThat(JobFilters.apply(jobs, null, "intern")).containsExactly(internship);
        assertThat(JobFilters.apply(jobs, null, "missing")).isEmpty();
    }

    @Test
    void normalizeIgnoresCaseAndPunctuationAndHandlesNull() {
        assertThat(JobFilters.normalize(null)).isEmpty();
        assertThat(JobFilters.normalize(" Full-time ")).isEqualTo("fulltime");
        assertThat(JobFilters.normalize("Part time")).isEqualTo("parttime");
    }

    private static GmailAdapter.Message message(String subject, String body) {
        return new GmailAdapter.Message(UUID.randomUUID().toString(), subject, body,
                Instant.parse("2026-12-11T10:00:00Z"));
    }

    private static JobQuery.Listing listing(
            String role,
            String company,
            String location,
            String type,
            String skills
    ) {
        return new JobQuery.Listing(UUID.randomUUID(), role, company, location, type,
                "Summary", skills, null, Instant.parse("2026-12-11T10:00:00Z"), "Email");
    }

    private static AIService aiReturning(String answer) {
        return new StubAi(answer, null);
    }

    private static AIService failingAi() {
        return new StubAi(null, new IllegalStateException("The provider is offline"));
    }

    private record StubAi(String answer, RuntimeException failure) implements AIService {

        @Override
        public UUID submit(TaskType type, String input) {
            if (failure != null) {
                throw failure;
            }
            return UUID.randomUUID();
        }

        @Override
        public UUID submit(UUID userId, TaskType type, String input) {
            return submit(type, input);
        }

        @Override
        public String run(TaskType type, String input) {
            if (failure != null) {
                throw failure;
            }
            return answer;
        }
    }
}
