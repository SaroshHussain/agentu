package com.agentu.classroom;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ClassroomCourseFilterTest {
    @Test
    void includesOtherCoursesWithSimilarNames() {
        assertThat(ClassroomCourseFilter.excludes(" Quran Seerah Fest (fall 2025) ")).isTrue();
        assertThat(ClassroomCourseFilter.excludes("Qur’anic Studies (Quiz) & Seerah (Quiz)")).isTrue();
        assertThat(ClassroomCourseFilter.excludes("Qur'anic Studies (Quiz) & Seerah (Quiz)")).isTrue();
        assertThat(ClassroomCourseFilter.excludes("Quran Seerah Fest (Fall 2026)")).isFalse();
        assertThat(ClassroomCourseFilter.excludes("Qur'anic Studies (Quiz)")).isFalse();
        assertThat(ClassroomCourseFilter.excludes("Seerah (Quiz)")).isFalse();
    }
}
