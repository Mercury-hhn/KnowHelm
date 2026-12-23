package com.example.learning.modules.stats.model;

/**
 * 班级 / 课程维度的作业完成情况。
 * <ul>
 *   <li>{@code assignments}：关联的作业数量。</li>
 *   <li>{@code expectedSubmissions}/{@code submitted}/{@code graded}：预期、实际提交与已批改数量。</li>
 *   <li>{@code submissionRate}/{@code gradedRate}：提交率与批改完成度（百分比）。</li>
 * </ul>
 */
public record ClassProgressStats(
    Long classId,
    Long courseId,
    String name,
    String courseTitle,
    long assignments,
    long expectedSubmissions,
    long submitted,
    long graded,
    double submissionRate,
    double gradedRate
) {
}

