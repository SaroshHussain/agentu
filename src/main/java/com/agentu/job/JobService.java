package com.agentu.job;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

/** Applies the Jobs-screen filters and converts stored rows to the wire model. */
@Service
class JobService {

    private final JobQuery jobs;

    JobService(JobQuery jobs) {
        this.jobs = jobs;
    }

    /**
     * Lists the signed-in student's jobs.
     *
     * @param userId signed-in student
     * @param type chip category from the Android Jobs screen; may be null
     * @param query free-text search; may be null
     * @return matching jobs, newest email first
     */
    List<JobDtos.JobView> list(UUID userId, String type, String query) {
        return JobFilters.apply(jobs.list(userId), type, query).stream()
                .map(JobDtos::job)
                .toList();
    }

    /**
     * Returns one job that belongs to the signed-in student.
     *
     * @param userId signed-in student
     * @param jobId job identifier
     * @return the job view
     * @throws JobNotFoundException when the id is unknown for this student
     */
    JobDtos.JobView find(UUID userId, UUID jobId) {
        return jobs.findById(userId, jobId)
                .map(JobDtos::job)
                .orElseThrow(JobNotFoundException::new);
    }
}
