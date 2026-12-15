package com.agentu.job;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.agentu.common.persistence.JobListing;
import com.agentu.common.persistence.JobMessageSource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Database-backed {@link JobQuery}; every lookup is scoped to one signed-in student. */
@Component
class JpaJobQuery implements JobQuery {

    private final JobListingRepository jobs;

    JpaJobQuery(JobListingRepository jobs) {
        this.jobs = jobs;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Listing> list(UUID userId) {
        Objects.requireNonNull(userId, "userId");
        return jobs.visible(userId, JobMessageSource.CONVERSATION).stream()
                .map(JpaJobQuery::listing)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Listing> findById(UUID userId, UUID jobId) {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(jobId, "jobId");
        return jobs.visibleById(jobId, userId, JobMessageSource.CONVERSATION).map(JpaJobQuery::listing);
    }

    private static Listing listing(JobListing job) {
        return new Listing(
                job.getId(),
                job.getRole(),
                job.getCompany(),
                job.getLocation(),
                job.getEmploymentType(),
                job.getRequirements(),
                job.getSkills(),
                job.getApplyUrl(),
                job.getReceivedAt(),
                job.getOriginalEmail());
    }
}
