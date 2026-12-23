package com.example.learning.modules.stats.model;

/**
 * 学习热力图单日数据。
 */
public record HeatmapDayView(
    String date,
    int count,
    int level
) {
}
