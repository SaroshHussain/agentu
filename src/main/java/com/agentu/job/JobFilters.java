package com.agentu.job;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * The {@code type} and {@code q} filters of {@code GET /api/jobs}.
 *
 * <p>The categories match the chips on the Android Jobs screen: all, internship, full-time,
 * part-time and remote. Comparison ignores case and punctuation, so {@code fulltime} matches the
 * stored value {@code Full-time}. The search matches the title, company, location and skills.</p>
 */
final class JobFilters {

    private JobFilters() {
    }

    static List<JobQuery.Listing> apply(List<JobQuery.Listing> jobs, String type, String query) {
        return jobs.stream()
                .filter(job -> matchesType(type, job))
                .filter(job -> matchesQuery(query, job))
                .toList();
    }

    static boolean matchesType(String category, JobQuery.Listing job) {
        String wanted = normalize(category);
        if (wanted.isEmpty() || wanted.equals("all")) {
            return true;
        }

        String type = normalize(job.employmentType());
        String location = normalize(job.location());
        return switch (wanted) {
            case "internship", "intern" -> type.contains("intern");
            case "remote" -> type.contains("remote") || location.contains("remote");
            case "parttime" -> type.contains("parttime");
            case "fulltime" -> type.contains("fulltime");
            default -> type.equals(wanted);
        };
    }

    static boolean matchesQuery(String query, JobQuery.Listing job) {
        String needle = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
        if (needle.isEmpty()) {
            return true;
        }
        return Stream.of(job.role(), job.company(), job.location(), job.skills())
                .filter(Objects::nonNull)
                .anyMatch(value -> value.toLowerCase(Locale.ROOT).contains(needle));
    }

    static String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
}
