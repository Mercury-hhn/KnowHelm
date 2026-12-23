package com.example.learning.modules.stats.model;

/**
 * 学生概览视图（兼容旧前端 overview 接口）。
 */
public record StudentOverviewView(
    int streak,
    int weeklyMinutes,
    long avgProgress,
    int badges
) {
}
