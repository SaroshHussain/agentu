package com.agentu.job;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.agentu.auth.InvalidSessionException;
import com.agentu.auth.persistence.UserAccountRepository;
import com.agentu.common.event.NewJobEvent;
import com.agentu.common.persistence.JobListing;
import com.agentu.common.persistence.JobMessageSource;
import com.agentu.common.persistence.UserAccount;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Syncs the signed-in student's Gmail into the Jobs list.
 *
 * <p>An email is skipped when it is not a job posting or when its message id was already imported,
 * so syncing twice creates no duplicates. Only newly stored jobs publish {@link NewJobEvent}, which
 * is what stops Z3 from notifying the student about old emails on every sync.</p>
 *
 * <p>Precondition: {@code userId} belongs to a signed-in student. Postcondition: every stored row
 * has a message id unique for that student, and the returned counts describe this one sync.</p>
 */
@Service
public class JobSyncService {

    private static final Logger log = LoggerFactory.getLogger(JobSyncService.class);

    private final GmailAdapter gmail;
    private final JobExtractionService extraction;
    private final JobListingRepository jobs;
    private final UserAccountRepository users;
    private final ApplicationEventPublisher events;

    JobSyncService(
            GmailAdapter gmail,
            JobExtractionService extraction,
            JobListingRepository jobs,
            UserAccountRepository users,
            ApplicationEventPublisher events
    ) {
        this.gmail = gmail;
        this.extraction = extraction;
        this.jobs = jobs;
        this.users = users;
        this.events = events;
    }

    /**
     * Imports new listings from the messages returned by the Gmail adapter.
     *
     * @param userId signed-in student
     * @return how many messages were scanned and how many new jobs were stored
     */
    @Transactional
    public JobDtos.SyncOutcome sync(UUID userId) {
        Objects.requireNonNull(userId, "userId");
        List<GmailAdapter.Message> messages = gmail.listMessages(userId);
        UserAccount user = users.findForSync(userId)
                .orElseThrow(() -> new InvalidSessionException("The signed-in account no longer exists"));
        int created = 0;
        for (GmailAdapter.Message message : messages) {
            var existing = jobs.findByUser_IdAndSourceMessageId(userId, message.externalId());
            if (existing.isPresent()) {
                existing.get().setMessageSource(message.source());
                continue;
            }
            if (message.source() != JobMessageSource.EMAIL) {
                continue;
            }
            Optional<JobExtraction> result = extraction.extract(message);
            if (result.isEmpty()) {
                continue;
            }
            JobListing listing = toListing(user, message, result.get());
            listing.setMessageSource(JobMessageSource.EMAIL);
            JobListing saved = jobs.save(listing);
            events.publishEvent(new NewJobEvent(userId, saved.getId()));
            created++;
        }

        var legacy = jobs.findByUser_IdAndMessageSourceIsNullOrderByReceivedAtDesc(userId, PageRequest.ofSize(30));
        var legacySources = gmail.sources(userId, legacy.stream().map(JobListing::getSourceMessageId).toList());
        for (JobListing listing : legacy) {
            JobMessageSource source = legacySources.get(listing.getSourceMessageId());
            if (source != null) {
                listing.setMessageSource(source);
            }
        }

        assert created <= messages.size();
        log.info("Job sync for user {} scanned {} message(s) and created {}", userId, messages.size(), created);
        return new JobDtos.SyncOutcome(messages.size(), created);
    }

    private static JobListing toListing(UserAccount user, GmailAdapter.Message message, JobExtraction job) {
        return new JobListing(
                user,
                message.externalId(),
                job.role(),
                job.company(),
                job.location(),
                job.employmentType(),
                job.summary(),
                job.skills(),
                job.applyUrl(),
                message.receivedAt(),
                job.originalEmail());
    }
}
