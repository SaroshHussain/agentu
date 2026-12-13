package com.agentu.dashboard;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import com.agentu.dashboard.DashboardController.AssignmentView;
import com.agentu.dashboard.DashboardController.CourseView;
import com.agentu.dashboard.DashboardController.MaterialView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Component
public final class ClassroomDashboardCache {

    private static final Logger log = LoggerFactory.getLogger(ClassroomDashboardCache.class);
    private static final Duration SNAPSHOT_TTL = Duration.ofHours(4);
    private static final Duration SYNC_TIME_TTL = Duration.ofDays(90);
    private static final long RETRY_DELAY_NANOS = Duration.ofSeconds(5).toNanos();
    private static final String SNAPSHOT_PREFIX = "agentu:classroom:snapshot:";
    private static final String SYNC_TIME_PREFIX = "agentu:classroom:last-sync:";

    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final Clock clock;
    private final AtomicBoolean warningLogged = new AtomicBoolean();
    private final AtomicLong retryAfterNanos = new AtomicLong();

    ClassroomDashboardCache(StringRedisTemplate redis, ObjectMapper json, Clock clock) {
        this.redis = redis;
        this.json = json;
        this.clock = clock;
    }

    public Optional<Snapshot> get(UUID userId) {
        if (redisBackoffActive()) {
            return Optional.empty();
        }
        try {
            String value = redis.opsForValue().get(snapshotKey(userId));
            redisAvailable();
            return value == null ? Optional.empty() : Optional.of(json.readValue(value, Snapshot.class));
        } catch (DataAccessException | JacksonException failure) {
            warn(failure);
            return Optional.empty();
        }
    }

    public Instant lastSuccessfulSync(UUID userId) {
        if (redisBackoffActive()) {
            return null;
        }
        try {
            String value = redis.opsForValue().get(syncTimeKey(userId));
            redisAvailable();
            return value == null ? null : Instant.parse(value);
        } catch (DataAccessException | DateTimeParseException failure) {
            warn(failure);
            return null;
        }
    }

    public void put(UUID userId, Snapshot snapshot) {
        if (redisBackoffActive()) {
            return;
        }
        try {
            redis.opsForValue().set(snapshotKey(userId), json.writeValueAsString(snapshot), SNAPSHOT_TTL);
            redisAvailable();
        } catch (DataAccessException | JacksonException failure) {
            warn(failure);
        }
    }

    public void markSynced(UUID userId) {
        if (redisBackoffActive()) {
            return;
        }
        try {
            redis.delete(snapshotKey(userId));
            redis.opsForValue().set(syncTimeKey(userId), clock.instant().toString(), SYNC_TIME_TTL);
            redisAvailable();
        } catch (DataAccessException failure) {
            warn(failure);
        }
    }

    private String snapshotKey(UUID userId) {
        return SNAPSHOT_PREFIX + userId;
    }

    private String syncTimeKey(UUID userId) {
        return SYNC_TIME_PREFIX + userId;
    }

    private boolean redisBackoffActive() {
        return System.nanoTime() < retryAfterNanos.get();
    }

    private void redisAvailable() {
        retryAfterNanos.set(0);
        warningLogged.set(false);
    }

    private void warn(Exception failure) {
        retryAfterNanos.set(System.nanoTime() + RETRY_DELAY_NANOS);
        if (warningLogged.compareAndSet(false, true)) {
            log.warn("Redis Classroom cache is unavailable; serving persisted H2 data ({})",
                    failure.getClass().getSimpleName());
        }
    }

    public record Snapshot(Instant refreshedAt, List<CourseView> courses, List<AssignmentView> assignments,
            List<MaterialView> materials) {
        public Snapshot {
            courses = List.copyOf(courses);
            assignments = List.copyOf(assignments);
            materials = List.copyOf(materials);
        }
    }
}
