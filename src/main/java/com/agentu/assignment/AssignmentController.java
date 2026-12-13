package com.agentu.assignment;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.agentu.auth.ApiException;
import com.agentu.auth.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/assignments")
class AssignmentController {

    private final AssignmentQuery assignments;
    private final CurrentUser currentUser;
    private final Clock clock;

    AssignmentController(AssignmentQuery assignments, CurrentUser currentUser, Clock clock) {
        this.assignments = assignments;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @GetMapping
    List<AssignmentView> list(@RequestParam(required = false) String status,
                              @RequestParam(required = false) UUID courseId) {
        var filter = parseStatus(status);
        var now = clock.instant();
        return assignments.list(userId()).stream()
                .filter(item -> courseId == null || courseId.equals(item.courseId()))
                .map(item -> view(new AssignmentQuery.Source(item, List.of(), null), now))
                .filter(item -> filter == null || filter == item.status())
                .toList();
    }

    @GetMapping("/{id}")
    AssignmentView find(@PathVariable UUID id) {
        return assignments.source(userId(), id)
                .map(item -> view(item, clock.instant()))
                .orElseThrow(() -> new AssignmentApiException(HttpStatus.NOT_FOUND, "NOT_FOUND",
                        "Assignment was not found"));
    }

    @GetMapping("/summary")
    WeeklySummary summary() {
        var now = clock.instant();
        var monday = LocalDate.ofInstant(now, ZoneOffset.UTC)
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        var start = monday.atStartOfDay().toInstant(ZoneOffset.UTC);
        var end = monday.plusWeeks(1).atStartOfDay().toInstant(ZoneOffset.UTC);
        int pending = 0;
        int dueSoon = 0;
        int overdue = 0;
        int submitted = 0;
        for (var item : assignments.list(userId())) {
            var dueAt = item.dueAt();
            if (dueAt == null || dueAt.isBefore(start) || !dueAt.isBefore(end)) {
                continue;
            }
            switch (AssignmentDeadline.classify(item.status(), dueAt, now)) {
                case PENDING -> pending++;
                case DUE_SOON -> dueSoon++;
                case OVERDUE -> overdue++;
                case SUBMITTED -> submitted++;
            }
        }
        return new WeeklySummary(start, end, pending + dueSoon + overdue + submitted,
                pending, dueSoon, overdue, submitted);
    }

    private AssignmentDeadline parseStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        try {
            return AssignmentDeadline.valueOf(status.strip().replace('-', '_').toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new AssignmentApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED",
                    "Status must be pending, due-soon, overdue or submitted");
        }
    }

    private UUID userId() {
        return currentUser.current()
                .orElseThrow(() -> new AssignmentApiException(HttpStatus.NOT_FOUND, "NOT_FOUND",
                        "Student account was not found"))
                .id();
    }

    private AssignmentView view(AssignmentQuery.Source source, Instant now) {
        var item = source.details();
        var attachments = source.attachments().stream()
                .map(file -> new AttachmentView(file.title(), file.contentType(), file.url())).toList();
        return new AssignmentView(item.id(), item.courseId(), item.title(), item.instructions(),
                item.attachmentText(), item.dueAt(), AssignmentDeadline.classify(item.status(), item.dueAt(), now),
                source.classroomUrl(), attachments);
    }

    record AssignmentView(UUID id, UUID courseId, String title, String instructions,
                          String attachmentText, Instant dueAt, AssignmentDeadline status,
                          String classroomUrl, List<AttachmentView> attachments) {
    }

    record AttachmentView(String title, String contentType, String url) {
    }

    record WeeklySummary(Instant weekStart, Instant weekEndExclusive, int total,
                         int pending, int dueSoon, int overdue, int submitted) {
    }

    private static final class AssignmentApiException extends ApiException {

        private AssignmentApiException(HttpStatus status, String code, String message) {
            super(status, code, message);
        }
    }
}
