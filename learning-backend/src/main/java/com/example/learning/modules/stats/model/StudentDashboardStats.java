package com.example.learning.modules.stats.model;

import java.util.List;

/**
 * 学生端仪表盘统计结果：
 * <ul>
 *   <li>{@code totalAssignments}/{@code submittedAssignments}/{@code pendingAssignments}：作业数量与待交情况。</li>
 *   <li>{@code submissionRate}/{@code gradedRate}：作业提交率与批改完成度（百分比）。</li>
 *   <li>{@code studyDates}/{@code studyHours}：近 7 天的学习日期与对应时长（小时）。</li>
 * </ul>
 */
public record StudentDashboardStats(
    long totalAssignments,
    long submittedAssignments,
    long gradedAssignments,
    long pendingAssignments,
    double submissionRate,
    double gradedRate,
    List<String> studyDates,
    List<Double> studyHours,
    double aiSessionRatio,
    int aiSessionCount,
    List<String> topCourseTags
) {
}
