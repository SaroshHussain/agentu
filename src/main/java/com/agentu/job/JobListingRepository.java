package com.agentu.job;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.agentu.common.persistence.JobListing;
import com.agentu.common.persistence.JobMessageSource;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;

/** Persistence for the listings discovered by {@link JobSyncService}. */
interface JobListingRepository extends JpaRepository<JobListing, UUID> {

    @Query("""
            select j from JobListing j where j.user.id = :userId
            and (j.messageSource is null or j.messageSource <> :excluded)
            order by j.receivedAt desc
            """)
    List<JobListing> visible(UUID userId, JobMessageSource excluded);

    @Query("""
            select j from JobListing j where j.id = :id and j.user.id = :userId
            and (j.messageSource is null or j.messageSource <> :excluded)
            """)
    Optional<JobListing> visibleById(UUID id, UUID userId, JobMessageSource excluded);

    Optional<JobListing> findByUser_IdAndSourceMessageId(UUID userId, String sourceMessageId);

    List<JobListing> findByUser_IdAndMessageSourceIsNullOrderByReceivedAtDesc(UUID userId, Pageable page);
}
