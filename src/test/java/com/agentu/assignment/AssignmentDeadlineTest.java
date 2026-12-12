package com.agentu.assignment;

import java.time.Instant;

import com.agentu.common.persistence.AssignmentStatus;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AssignmentDeadlineTest {

    @Test
    void classifiesDeadlineBoundariesAndGivesSubmissionPriority() {
        var now = Instant.parse("2026-12-12T12:00:00Z");
        assertThat(status(now.minusNanos(1), now)).isEqualTo("OVERDUE");
        assertThat(status(now, now)).isEqualTo("DUE_SOON");
        assertThat(status(now.plusSeconds(172800), now)).isEqualTo("DUE_SOON");
        assertThat(status(now.plusSeconds(172800).plusNanos(1), now)).isEqualTo("PENDING");
        assertThat(status(null, now)).isEqualTo("PENDING");
        assertThat(AssignmentDeadline.classify(AssignmentStatus.SUBMITTED, now.minusSeconds(1), now).name())
                .isEqualTo("SUBMITTED");
    }

    private String status(Instant dueAt, Instant now) {
        return AssignmentDeadline.classify(AssignmentStatus.PENDING, dueAt, now).name();
    }
}
