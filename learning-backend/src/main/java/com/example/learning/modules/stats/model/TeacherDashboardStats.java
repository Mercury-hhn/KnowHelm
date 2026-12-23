package com.example.learning.modules.stats.model;

import java.util.List;

/**
 * 教师端仪表盘统计结果：
 * <ul>
 *   <li>{@code totalAssignments}/{@code totalExpectedSubmissions}：布置的作业总量与预期提交人数。</li>
 *   <li>{@code totalSubmissions}/{@code totalGraded}：实际提交与已批改数量。</li>
 *   <li>{@code overallSubmissionRate}/{@code overallGradedRate}：整体提交率与批改率（百分比）。</li>
 *   <li>{@code classes}：班级或课程维度的作业完成情况明细。</li>
 * </ul>
 */
public record TeacherDashboardStats(
    long totalAssignments,
    long totalExpectedSubmissions,
    long totalSubmissions,
    long totalGraded,
    double overallSubmissionRate,
    double overallGradedRate,
    List<ClassProgressStats> classes,
    double aiGradingRatio,
    List<Long> activeClassTop,
    List<Long> activeClassCold
) {
}
