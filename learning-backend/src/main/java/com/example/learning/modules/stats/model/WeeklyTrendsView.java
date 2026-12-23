package com.example.learning.modules.stats.model;

import java.util.List;

/**
 * 周趋势视图：提供近 7 天报名/提交/批改以及个人与同 cohort 平均进度序列。
 */
public record WeeklyTrendsView(
    List<String> dates,
    List<Long> enroll,
    List<Long> submission,
    List<Long> graded,
    List<Double> personalProgress,
    List<Double> cohortProgress
) {
}
