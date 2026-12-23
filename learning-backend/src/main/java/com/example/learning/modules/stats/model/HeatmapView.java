package com.example.learning.modules.stats.model;

import java.util.List;

/**
 * 学习热力图视图。
 */
public record HeatmapView(
    List<HeatmapDayView> data,
    int year
) {
}
