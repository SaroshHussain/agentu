package com.agentu.job;

import java.time.Instant;

/**
 * Wire models for {@code GET /api/jobs} and {@code GET /api/jobs/{id}}.
 *
 * <p>The field names follow {@code docs/BACKEND_API_CONTRACT.md} in the Android repository. The
 * stored {@code role} and {@code requirements} are exposed as {@code title} and {@code summary} so
 * the mobile client keeps its existing names.</p>
 */
final class JobDtos {

    private JobDtos() {
    }

    record JobView(
            String id,
            String title,
            String company,
            String location,
            String type,
            Instant receivedAt,
            String summary,
            String skills,
            String originalEmail,
            String applyUrl,
            String recordType
    ) {
    }

    static JobView job(JobQuery.Listing job) {
        return new JobView(
                job.id().toString(),
                job.role(),
                job.company(),
                job.location(),
                job.employmentType(),
                job.receivedAt(),
                job.requirements(),
                job.skills(),
                job.originalEmail(),
                job.applyUrl(),
                JobQuery.LISTING_RECORD_TYPE);
    }

    /** Result of one Gmail sync, reported through response headers. */
    record SyncOutcome(int scanned, int created) {
    }
}
