package com.example.learning.modules.stats.model;

/**
 * 学生学习概要视图。
 */
public record MyStatsView(
    long enrolled,
    long finished,
    double hours,
    Double averageProgress,
    Double cohortAverageProgress
) {
}
