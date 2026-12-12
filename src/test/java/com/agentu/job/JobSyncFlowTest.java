package com.agentu.job;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

import com.agentu.common.event.NewJobEvent;
import org.junit.jupiter.api.Test;
import org.springframework.context.PayloadApplicationEvent;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Contract tests for Z2 job discovery: Gmail sync, extraction, filtering and detail.
 *
 * <p>Six fixture emails are returned by the mock Gmail adapter, three of which are job postings.
 * The non-job emails must never become rows, and syncing twice must not duplicate anything.</p>
 */
class JobSyncFlowTest extends JobApiTestSupport {

    @Test
    void sync_returnsNoContentAndReportsHowManyJobsWereCreated() {
        String token = token();

        ApiClient.Reply reply = sync(token);

        assertThat(reply.status()).isEqualTo(204);
        assertThat(reply.header("X-Jobs-Created")).isEqualTo("3");
        assertThat(reply.header("X-Jobs-Scanned")).isEqualTo("6");
    }

    @Test
    void sync_extractsOnlyTheJobEmails() {
        String token = token();

        sync(token);

        List<Map<String, Object>> jobs = api.get("/api/jobs", token).list("$");
        assertThat(jobs).hasSize(3);
        assertThat(jobs).extracting(job -> job.get("company"))
                .containsExactlyInAnyOrder("Example Labs", "Northstar Systems", "Cedar Software");
        assertThat(jobs).extracting(job -> job.get("title"))
                .containsExactlyInAnyOrder("Java Intern", "Summer Backend Internship", "Graduate QA Trainee");
    }

    @Test
    void sync_mapsTheWireContractFields() {
        String token = token();
        sync(token);

        Map<String, Object> backend = jobFrom(token, "Northstar Systems");

        assertThat(backend.get("id")).isNotNull();
        assertThat(backend.get("type")).isEqualTo("Internship");
        assertThat(backend.get("location")).isEqualTo("Lahore");
        assertThat(backend.get("applyUrl")).isEqualTo("https://example.test/jobs/backend-intern");
        assertThat((String) backend.get("skills")).contains("Java").contains("SQL");
        assertThat(Instant.parse((String) backend.get("receivedAt"))).isEqualTo(Instant.parse("2026-12-11T08:30:00Z"));
        assertThat((String) backend.get("originalEmail")).contains("Hi Zain").contains("Lahore");
    }

    @Test
    void sync_twiceCreatesNoDuplicates() {
        String token = token();
        sync(token);

        ApiClient.Reply second = sync(token);

        assertThat(second.status()).isEqualTo(204);
        assertThat(second.header("X-Jobs-Created")).isEqualTo("0");
        assertThat(api.get("/api/jobs", token).list("$")).hasSize(3);
    }

    @Test
    void list_filtersByEmploymentTypeIgnoringCaseAndPunctuation() {
        String token = token();
        sync(token);

        assertThat(api.get("/api/jobs?type=internship", token).list("$"))
                .extracting(job -> job.get("company"))
                .containsExactlyInAnyOrder("Example Labs", "Northstar Systems");
        assertThat(api.get("/api/jobs?type=fulltime", token).list("$"))
                .extracting(job -> job.get("company"))
                .containsExactly("Cedar Software");
        assertThat(api.get("/api/jobs?type=remote", token).list("$")).isEmpty();
    }

    @Test
    void list_searchesTitleCompanyLocationAndSkills() {
        String token = token();
        sync(token);

        assertThat(api.get("/api/jobs?q=sql", token).list("$"))
                .extracting(job -> job.get("company"))
                .containsExactlyInAnyOrder("Northstar Systems", "Cedar Software");
        assertThat(api.get("/api/jobs?q=LAHORE", token).list("$"))
                .extracting(job -> job.get("company"))
                .containsExactly("Northstar Systems");
        assertThat(api.get("/api/jobs?q=cedar", token).list("$"))
                .extracting(job -> job.get("company"))
                .containsExactly("Cedar Software");
    }

    @Test
    void list_isNewestFirst() {
        String token = token();
        sync(token);

        List<String> companies = api.get("/api/jobs", token).list("$").stream()
                .map(job -> (String) job.get("company"))
                .collect(Collectors.toList());

        assertThat(companies).containsExactly("Example Labs", "Northstar Systems", "Cedar Software");
    }

    @Test
    void detail_returnsTheOriginalEmail() {
        String token = token();
        sync(token);
        String id = (String) jobFrom(token, "Cedar Software").get("id");

        ApiClient.Reply reply = api.get("/api/jobs/" + id, token);

        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.text("$.company")).isEqualTo("Cedar Software");
        assertThat(reply.text("$.originalEmail")).contains("Cedar Software is hiring");
        assertThat(reply.text("$.applyUrl")).isEqualTo("https://example.test/jobs/qa-trainee");
    }

    @Test
    void detail_forAnUnknownJobReturnsACodedNotFound() {
        String token = token();

        ApiClient.Reply reply = api.get("/api/jobs/" + UUID.randomUUID(), token);

        assertThat(reply.status()).isEqualTo(404);
        assertThat(reply.text("$.code")).isEqualTo("JOB_NOT_FOUND");
        assertThat(reply.text("$.requestId")).isNotBlank();
    }

    @Test
    void jobs_areScopedToTheSignedInUser() {
        String firstToken = token();
        String secondToken = token();
        sync(firstToken);
        String firstJobId = (String) api.get("/api/jobs", firstToken).list("$").getFirst().get("id");

        assertThat(api.get("/api/jobs", secondToken).list("$")).isEmpty();
        assertThat(api.get("/api/jobs/" + firstJobId, secondToken).status()).isEqualTo(404);
    }

    @Test
    void jobEndpoints_requireAuthentication() {
        assertThat(api.get("/api/jobs", null).status()).isEqualTo(401);
        assertThat(api.get("/api/jobs/" + UUID.randomUUID(), null).status()).isEqualTo(401);
        assertThat(sync(null).status()).isEqualTo(401);
    }

    @Test
    void sync_publishesOneNewJobEventPerCreatedJob() {
        String token = token();
        String userId = api.get("/api/me", token).text("$.id");
        var events = new CopyOnWriteArrayList<NewJobEvent>();
        context.addApplicationListener(event -> {
            if (event instanceof PayloadApplicationEvent<?> payload
                    && payload.getPayload() instanceof NewJobEvent newJob) {
                events.add(newJob);
            }
        });

        sync(token);
        assertThat(events).hasSize(3);
        assertThat(events).allSatisfy(event -> assertThat(event.userId().toString()).isEqualTo(userId));
        assertThat(events).extracting(NewJobEvent::jobId).doesNotContainNull();

        sync(token);
        assertThat(events).hasSize(3);
    }

    private Map<String, Object> jobFrom(String token, String company) {
        return api.get("/api/jobs", token).list("$").stream()
                .filter(job -> company.equals(job.get("company")))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No job for " + company));
    }
}
