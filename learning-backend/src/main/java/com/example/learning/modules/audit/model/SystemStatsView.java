package com.example.learning.modules.audit.model;

/**
 * 管理端系统统计视图。
 */
public record SystemStatsView(
    long totalUsers,
    long totalCourses,
    long totalPodcasts,
    long totalDocuments,
    long pendingPodcasts
) {}
