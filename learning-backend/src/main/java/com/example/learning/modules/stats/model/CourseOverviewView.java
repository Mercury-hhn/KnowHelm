package com.example.learning.modules.stats.model;

/**
 * 课程概览视图：用于批量展示课程报名人数与完成率。
 */
public record CourseOverviewView(
    Long courseId,
    String title,
    long enrollCount,
    double finishRate
) {
}
