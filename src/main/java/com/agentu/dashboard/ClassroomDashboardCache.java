package com.agentu.dashboard;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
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
    public static final Duration FRESHNESS = Duration.ofHours(4);
    private static final long RETRY_DELAY_NANOS = Duration.ofSeconds(5).toNanos();
    private static final String SNAPSHOT_PREFIX = "agentu:classroom:snapshot:v2:";

    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final AtomicBoolean warningLogged = new AtomicBoolean();
    private final AtomicLong retryAfterNanos = new AtomicLong();

    ClassroomDashboardCache(StringRedisTemplate redis, ObjectMapper json) {
        this.redis = redis;
        this.json = json;
    }

    public Optional<Snapshot> get(UUID userId, Instant refreshedAt) {
        if (redisBackoffActive()) {
            return Optional.empty();
        }
        try {
            String value = redis.opsForValue().get(snapshotKey(userId));
            redisAvailable();
            Snapshot snapshot = value == null ? null : json.readValue(value, Snapshot.class);
            // The H2 sync timestamp is the revision. A Redis outage during a refresh
            // cannot make us serve a prior snapshot once Redis becomes reachable.
            return snapshot != null && Objects.equals(refreshedAt, snapshot.refreshedAt())
                    ? Optional.of(snapshot) : Optional.empty();
        } catch (DataAccessException | JacksonException failure) {
            warn(failure);
            return Optional.empty();
        }
    }

    public void put(UUID userId, Snapshot snapshot) {
        if (redisBackoffActive()) {
            return;
        }
        try {
            redis.opsForValue().set(snapshotKey(userId), json.writeValueAsString(snapshot), FRESHNESS);
            redisAvailable();
        } catch (DataAccessException | JacksonException failure) {
            warn(failure);
        }
    }

    private String snapshotKey(UUID userId) {
        return SNAPSHOT_PREFIX + userId;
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
