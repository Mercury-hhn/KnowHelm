package com.example.learning.modules.stats.model;

/**
 * 单门课程报名与完成率视图。
 */
public record CourseStatsView(
    long enrollCount,
    double finishRate
) {
}
