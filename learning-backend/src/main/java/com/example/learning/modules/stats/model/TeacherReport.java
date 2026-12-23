package com.example.learning.modules.stats.model;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 教师运营报表：汇总课程/班级活跃度、AI 使用情况、风险学员等指标。
 */
public record TeacherReport(TeacherReportSummary summary,
                            List<CourseEngagement> courses,
                            List<ClassEngagement> classes,
                            List<ActivityHotspot> activityHotspots,
                            AiInsight aiInsights,
                            AlertSettings alertSettings,
                            List<RiskStudent> riskStudents) {

    public record TeacherReportSummary(long totalCourses,
                                       long activeCourses,
                                       long totalClasses,
                                       long activeClasses,
                                       double assignmentCompletionRate,
                                       double aiGradingAdoptionRate,
                                       long totalStudents,
                                       long riskStudents,
                                       double riskRatio) {
    }

    public record CourseEngagement(Long courseId,
                                   String courseTitle,
                                   long assignments,
                                   long submissions,
                                   long graded,
                                   double completionRate,
                                   boolean active) {
    }

    public record ClassEngagement(Long classId,
                                  String className,
                                  long assignments,
                                  long submissions,
                                  long activities,
                                  double completionRate) {
    }

    public record ActivityHotspot(String type, long count) {
    }

    public record AiInsight(long auditedAssignments,
                            long aiAssignments,
                            long manualAssignments,
                            double aiUsageRate,
                            double averageScoreShift,
                            double averageScore) {
    }

    public record AlertSettings(double completionThreshold,
                                double riskThreshold) {
    }

    public record RiskStudent(Long userId,
                              String nickname,
                              LocalDateTime lastActiveAt,
                              String riskFlags) {
    }
}
