package com.agentu.job;

import java.util.List;
import java.util.UUID;

import com.agentu.auth.CurrentUser;
import com.agentu.auth.InvalidSessionException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Z2 endpoints for the Jobs screen and the sync button.
 *
 * <p>Every call is scoped to the bearer session, so one student can never list or open another
 * student's jobs. The bearer check itself is applied by the Z1 interceptor because all
 * {@code /api/**} routes are protected by default.</p>
 */
@RestController
@RequestMapping("/api/jobs")
class JobController {

    static final String SCANNED_HEADER = "X-Jobs-Scanned";
    static final String CREATED_HEADER = "X-Jobs-Created";

    private final CurrentUser currentUser;
    private final JobService jobs;
    private final JobSyncService sync;

    JobController(CurrentUser currentUser, JobService jobs, JobSyncService sync) {
        this.currentUser = currentUser;
        this.jobs = jobs;
        this.sync = sync;
    }

    /**
     * Lists jobs, optionally filtered the same way as the Android chips.
     *
     * @param type all, internship, fulltime, parttime or remote; omitted means all
     * @param query text matched against title, company, location and skills
     * @return matching jobs, newest email first
     */
    @GetMapping
    public List<JobDtos.JobView> list(
            @RequestParam(required = false) String type,
            @RequestParam(name = "q", required = false) String query
    ) {
        return jobs.list(currentUserId(), type, query);
    }

    /**
     * Returns one job including its original email.
     *
     * @param id job identifier
     * @return the job
     */
    @GetMapping("/{id}")
    public JobDtos.JobView find(@PathVariable UUID id) {
        return jobs.find(currentUserId(), id);
    }

    /**
     * Imports new job emails. The counts are returned as headers so the body stays empty.
     *
     * @return 204 with {@code X-Jobs-Scanned} and {@code X-Jobs-Created}
     */
    @PostMapping("/sync")
    public ResponseEntity<Void> sync() {
        JobDtos.SyncOutcome outcome = sync.sync(currentUserId());
        return ResponseEntity.noContent()
                .header(SCANNED_HEADER, Integer.toString(outcome.scanned()))
                .header(CREATED_HEADER, Integer.toString(outcome.created()))
                .build();
    }

    private UUID currentUserId() {
        return currentUser.current()
                .orElseThrow(() -> new InvalidSessionException("No user is signed in"))
                .id();
    }
}
