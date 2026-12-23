package com.example.learning.modules.analytics.model;

import java.util.List;

public record TeacherInnovationEvaluationView(
    Summary summary,
    CohortComparison cohortComparison,
    List<FeatureStat> features,
    List<CourseImpact> courses
) {

    public static TeacherInnovationEvaluationView empty() {
        return new TeacherInnovationEvaluationView(
            new Summary(0L, 0, 0, 0, 0d, 0d),
            new CohortComparison(0, 0, 0d, 0d, 0d, 0d, 0d, 0d, 0d, 0d, 0d, 0d, 0d, 0d),
            List.of(),
            List.of()
        );
    }

    public record Summary(
        Long totalEvents,
        int activeUsers,
        int totalStudents,
        int participatingCourses,
        double adoptionRate,
        double averageMasteryScore
    ) {
    }

    public record CohortComparison(
        int activeUsers,
        int baselineUsers,
        double activeCompletionRate,
        double baselineCompletionRate,
        double completionLift,
        double activeStudyHours,
        double baselineStudyHours,
        double studyLift,
        double activeAverageScore,
        double baselineAverageScore,
        double scoreLift,
        double activeMasteryScore,
        double baselineMasteryScore,
        double masteryLift
    ) {
    }

    public record FeatureStat(
        String featureKey,
        String eventType,
        long eventCount,
        int activeUsers,
        int activeCourses,
        double averageCompletionRate,
        double averageStudyHours,
        double averageScore,
        double averageMasteryScore
    ) {
    }

    public record CourseImpact(
        Long courseId,
        String courseTitle,
        long eventCount,
        int activeUsers,
        double averageCompletionRate,
        double averageStudyHours,
        double averageScore,
        double averageMasteryScore
    ) {
    }
}
