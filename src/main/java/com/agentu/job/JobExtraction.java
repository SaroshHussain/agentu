package com.agentu.job;

import java.util.Objects;

/**
 * One job posting extracted from an email.
 *
 * <p>This is the internal shape shared by the AI parser and the rule-based fallback. It is turned
 * into a {@code JobListing} row by {@link JobSyncService}.</p>
 */
record JobExtraction(
        String role,
        String company,
        String location,
        String employmentType,
        String summary,
        String skills,
        String applyUrl,
        String originalEmail
) {

    JobExtraction {
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(company, "company");
    }
}
