package com.agentu.job;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.agentu.common.persistence.JobListing;
import org.springframework.data.jpa.repository.JpaRepository;

/** Persistence for the listings discovered by {@link JobSyncService}. */
interface JobListingRepository extends JpaRepository<JobListing, UUID> {

    List<JobListing> findByUser_IdOrderByReceivedAtDesc(UUID userId);

    Optional<JobListing> findByIdAndUser_Id(UUID id, UUID userId);

    boolean existsByUser_IdAndSourceMessageId(UUID userId, String sourceMessageId);
}
