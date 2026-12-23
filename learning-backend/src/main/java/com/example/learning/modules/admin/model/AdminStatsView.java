package com.example.learning.modules.admin.model;

/**
 * 管理端系统统计视图。
 */
public record AdminStatsView(
    long users,
    long courses,
    long classes,
    long resources
) {
}
