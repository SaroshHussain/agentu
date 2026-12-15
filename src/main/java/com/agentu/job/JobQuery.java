package com.agentu.job;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Read access to the job listings discovered in the student's Gmail.
 *
 * <p>The record fields keep the names from the M1 shared contract. The mobile client receives
 * {@code requirements} as {@code summary} and reads the rest unchanged.</p>
 */
public interface JobQuery {

    String LISTING_RECORD_TYPE = "JOB_LISTING";

    /**
     * Lists the signed-in student's jobs, newest email first.
     *
     * @param userId signed-in student
     * @return an empty list when the student has not synced yet
     */
    List<Listing> list(UUID userId);

    /**
     * Finds one job that belongs to the signed-in student.
     *
     * @param userId signed-in student
     * @param jobId job identifier
     * @return the job, or empty when it does not exist for this student
     */
    Optional<Listing> findById(UUID userId, UUID jobId);

    record Listing(
            UUID id,
            String role,
            String company,
            String location,
            String employmentType,
            String requirements,
            String skills,
            String applyUrl,
            Instant receivedAt,
            String originalEmail
    ) {
    }
}
