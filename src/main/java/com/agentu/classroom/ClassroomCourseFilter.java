package com.agentu.classroom;

public final class ClassroomCourseFilter {
    private ClassroomCourseFilter() {
    }

    public static boolean excludes(String title) {
        String name = title.strip().replace('’', '\'');
        return "Quran Seerah Fest (Fall 2025)".equalsIgnoreCase(name)
                || "Qur'anic Studies (Quiz) & Seerah (Quiz)".equalsIgnoreCase(name);
    }
}
